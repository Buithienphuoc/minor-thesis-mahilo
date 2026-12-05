package mahilo.bootstrap.novelty

import scala.concurrent.duration.*
import cats.effect.IO
import mahilo.adapters.local.Script.*
import mahilo.application.port.out.{LlmReply, LlmRequest}
import mahilo.bootstrap.TeamBrain

/** Bộ não giả lập cho hội đồng thẩm định: CHỈ để thử luồng (tool, hàng đợi, chuyển giai đoạn) khi không có LLM thật.
  *
  * Khác [[mahilo.bootstrap.research.ResearchBrain]], nó cố ý KHÔNG soạn sẵn lập luận: tranh luận về tính mới mà soạn
  * sẵn thì không chứng minh được gì. Mọi nội dung nó nộp đều bắt đầu bằng [[NoveltyBrain.Marker]] để không ai nhầm là
  * ý kiến thật.
  */
final class NoveltyBrain(board: NoveltyBoard, thinking: FiniteDuration = Duration.Zero):

  private val chairName = NoveltyCouncil.chair.name.value
  private val members   = NoveltyCouncil.council.map(_.name.value).toSet
  private val dispatched = java.util.concurrent.ConcurrentHashMap.newKeySet[String]()

  def handles(agent: Option[String]): Boolean = agent.exists(a => a == chairName || members.contains(a))

  def reply(req: LlmRequest): IO[LlmReply] =
    val t = TeamBrain.turn(req)
    IO.sleep(thinking) *> (if t.agent == chairName then chair(t.fromQueue, t.lastTool) else member(t.agent, t.fromQueue, t.lastTool))

  private def chair(fromQueue: Boolean, lastTool: Option[(String, String)]): IO[LlmReply] =
    (fromQueue, lastTool.map(_._1)) match
      case (false, None)                   => call("open_inquiry", "question" -> NoveltyCouncil.request)
      case (false, Some("open_inquiry"))   => next
      case (true, None)                    => call("board_status")
      case (true, Some("board_status"))    => next
      case (_, Some("chat_with_agent"))    => say("Đã nhờ các thành viên.")
      case (_, Some("contact_human"))      => say("Đã báo người dùng.")
      case (_, Some(other))                => say(s"Xong bước $other.")
      case (false, _)                      => say("…")

  private def next: IO[LlmReply] =
    board.get.flatMap { st =>
      val step = s"${st.inquiryId}:${st.phaseId}:${st.latest.fold(0)(_.version)}"
      st.stage match
        case NoveltyStage.Done if dispatched.add(step) =>
          call("contact_human", "message" -> s"${NoveltyBrain.Marker} Hội đồng đã chạy hết các giai đoạn (hồ sơ v${st.latest.fold(0)(_.version)}).")
        case _ if st.waitingFor.nonEmpty && dispatched.add(step) =>
          val ask = s"Inquiry ${st.inquiryId}, phase '${st.phaseId}': please ${NoveltyCouncil.askTask(st)}"
          calls(st.waitingFor.map(m => "chat_with_agent" -> Map("agent_name" -> m, "question" -> ask))*)
        case _ => say(s"Giai đoạn ${st.phaseId}: chờ ${st.waitingFor.mkString(", ")}.")
    }

  private def member(me: String, fromQueue: Boolean, lastTool: Option[(String, String)]): IO[LlmReply] =
    lastTool match
      case None if fromQueue => call("read_board")
      case None              => say(s"Mình là $me trong hội đồng thẩm định. Nhắn $chairName để bắt đầu.")
      case Some(("read_board", _)) =>
        board.get.flatMap { st =>
          if !st.waitingFor.contains(me) then say("Không có việc cho mình ở giai đoạn này.")
          else st.stage match
            case NoveltyStage.SignOff   => call("sign_off", "verdict" -> "APPROVE", "comments" -> s"${NoveltyBrain.Marker} $me ký thử.")
            case NoveltyStage.Synthesis => call("submit_dossier", "content" -> NoveltyBrain.dossier, "changes" -> s"${NoveltyBrain.Marker} bản thử")
            case _ => call("post_contribution", "content" -> s"${NoveltyBrain.Marker} $me · ${st.phaseId}: nội dung giữ chỗ để thử luồng, không phải ý kiến.")
        }
      case Some((_, result)) if result.contains("Now tell") =>
        call("chat_with_agent", "agent_name" -> chairName, "question" -> s"$me: đã nộp xong phần của giai đoạn.")
      case Some(_) => say("Đã ghi.")

object NoveltyBrain:
  val Marker = "[GIẢ LẬP · không phải tranh luận thật]"

  val dossier: String =
    (s"# Hồ sơ bằng chứng\n\n$Marker" :: NoveltyCouncil.dossierSections.map(s => s"## $s\n\n$Marker")).mkString("\n\n")
