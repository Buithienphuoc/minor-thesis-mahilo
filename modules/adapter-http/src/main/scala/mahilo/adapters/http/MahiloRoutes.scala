package mahilo.adapters.http

import java.time.Instant
import cats.effect.IO
import cats.effect.std.Console
import fs2.Stream
import io.circe.Json
import io.circe.syntax.*
import org.http4s.*
import org.http4s.circe.*
import org.http4s.dsl.io.*
import org.http4s.server.websocket.WebSocketBuilder2
import org.http4s.websocket.WebSocketFrame
import mahilo.application.Mahilo
import mahilo.application.port.in.ChatOutcome
import mahilo.application.port.out.MessageQuery
import mahilo.domain.AgentName

/** ADAPTER VÀO (driving): dịch HTTP/WebSocket thành lời gọi port vào của lõi.
  * Python: các route FastAPI trong `server.py`.
  *
  * Route này không chứa logic nghiệp vụ nào: đọc tham số → gọi use case → in JSON.
  */
final class MahiloRoutes(mahilo: Mahilo, gateway: WebSocketHumanGateway):

  private def epoch(s: Double): Instant = Instant.ofEpochMilli((s * 1000).toLong)

  def routes(ws: WebSocketBuilder2[IO]): HttpRoutes[IO] = HttpRoutes.of[IO] {

    case GET -> Root / "health" => Ok(Json.obj("status" -> "ok".asJson))

    case GET -> Root / "agents" =>
      mahilo.observe.agents.flatMap(as => Ok(Json.arr(as.map(JsonViews.agent)*)))

    case POST -> Root / "agents" / name / "activate" =>
      mahilo.admin.activate(AgentName(name)).flatMap {
        case true  => Ok(Json.obj("activated" -> name.asJson))
        case false => NotFound(Json.obj("error" -> s"Agent '$name' is not registered".asJson))
      }

    // Chat qua REST (tiện để thử bằng curl). WebSocket bên dưới làm đúng việc này.
    case req @ POST -> Root / "chat" / name =>
      req.as[String].flatMap(text => mahilo.chat.chat(AgentName(name), text)).flatMap {
        case ChatOutcome.Replied(text, active) =>
          Ok(Json.obj("response" -> text.asJson, "activated_agents" -> active.map(_.value).asJson))
        case ChatOutcome.AgentNotFound(a) => NotFound(Json.obj("error" -> s"Agent '${a.value}' is not registered".asJson))
        case ChatOutcome.AgentInactive(a) => Conflict(Json.obj("error" -> s"Agent ${a.value} is not active.".asJson))
        case ChatOutcome.Failed(a, err)   => BadGateway(Json.obj("error" -> MahiloRoutes.llmFailure(a, err).asJson))
      }

    case GET -> Root / "messages" :? SenderQ(s) +& RecipientQ(r) +& StartQ(from) +& EndQ(to) +& LimitQ(limit) =>
      val q = MessageQuery(s.map(AgentName(_)), r.map(AgentName(_)), from.map(epoch), to.map(epoch), limit.getOrElse(100))
      mahilo.observe.messages(q).flatMap(ms => Ok(Json.arr(ms.map(JsonViews.stored)*)))

    case GET -> Root / "conversations" / a / b :? LimitQ(limit) =>
      mahilo.observe.conversation(AgentName(a), AgentName(b), limit.getOrElse(50))
        .flatMap(es => Ok(Json.arr(es.map(JsonViews.envelope)*)))

    case GET -> Root / "metrics" :? AgentQ(agent) =>
      mahilo.observe.metrics(agent.map(AgentName(_))).flatMap(m => Ok(JsonViews.metrics(m)))

    case GET -> Root / "policies" =>
      mahilo.observe.policies.flatMap(ps => Ok(Json.arr(ps.map(JsonViews.policy)*)))

    case POST -> Root / "policies" / name / "enable"  => mahilo.admin.enablePolicy(name) *> Ok(Json.obj("enabled" -> name.asJson))
    case POST -> Root / "policies" / name / "disable" => mahilo.admin.disablePolicy(name) *> Ok(Json.obj("disabled" -> name.asJson))

    case GET -> Root / "policies" / "violations" :? LimitQ(limit) +& PolicyQ(p) =>
      mahilo.observe.violations(limit.getOrElse(100), p).flatMap(vs => Ok(Json.arr(vs.map(JsonViews.violation)*)))

    // Python: @app.websocket("/ws/{agent_name}")
    case GET -> Root / "ws" / name => websocket(ws, AgentName(name))
  }

  /** Mỗi kết nối: đăng ký với gateway (để nhận tin `contact_human`), rồi với mỗi frame text
    * nhận được thì gọi `ChatUseCase` và đẩy câu trả lời vào cùng hàng đợi gửi đi.
    *
    * Lỗi của một tin (vd. API LLM báo hết credit) chỉ thành một frame "Error: ..." gửi về
    * client; kết nối vẫn mở để gửi tin tiếp theo. Nếu để exception lọt ra khỏi stream,
    * Ember sẽ đóng luôn WebSocket.
    */
  private def websocket(ws: WebSocketBuilder2[IO], agent: AgentName): IO[Response[IO]] =
    ws.build(
        sendReceive = (in: Stream[IO, WebSocketFrame]) =>
          Stream.resource(gateway.connect(agent)).flatMap { outbox =>
            val replies = in.collect { case WebSocketFrame.Text(text, _) => text }.evalMap { text =>
              mahilo.chat.chat(agent, text).flatMap {
                case ChatOutcome.Replied(reply, _) => outbox.offer(reply)
                case ChatOutcome.AgentNotFound(a)  => outbox.offer(s"Error: Agent '${a.value}' is not registered with the server")
                case ChatOutcome.AgentInactive(a)  => outbox.offer(s"Agent ${a.value} is not active.")
                case ChatOutcome.Failed(a, err)    => outbox.offer(MahiloRoutes.llmFailure(a, err))
              }.handleErrorWith { e =>
                // Lưới an toàn cho lỗi ngoài lượt chat (lõi đã tự bắt lỗi LLM thành `Failed`).
                Console[IO].errorln(s"[ws] ${agent.value}: lỗi khi xử lý tin (${e.getClass.getName}): ${e.getMessage}") *>
                  outbox.offer(s"Error: ${agent.value} could not process your message: ${e.getMessage}")
              }
            }
            // Ping định kỳ để kết nối của agent ít tin (vd reviewer chỉ nói chuyện với agent khác)
            // không bị server đóng vì "idle" sau 60 giây; trình duyệt tự trả Pong.
            val keepAlive = Stream.awakeEvery[IO](MahiloRoutes.PingEvery).as(WebSocketFrame.Ping())
            Stream.fromQueueUnterminated(outbox).map(WebSocketFrame.Text(_)).merge(keepAlive).concurrently(replies)
          }
      )

object MahiloRoutes:
  /** Khoảng cách giữa hai lần ping WebSocket; phải nhỏ hơn idle timeout của Ember (mặc định 60 giây). */
  val PingEvery: scala.concurrent.duration.FiniteDuration = scala.concurrent.duration.DurationInt(20).seconds

  /** Câu báo lỗi gửi cho người dùng khi lượt chat hỏng vì LLM. */
  def llmFailure(agent: AgentName, error: String): String =
    s"Error: ${agent.value} could not reply because the LLM call failed: $error"
