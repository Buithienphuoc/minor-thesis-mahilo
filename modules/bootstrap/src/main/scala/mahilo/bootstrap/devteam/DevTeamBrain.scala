package mahilo.bootstrap.devteam

import scala.concurrent.duration.*
import cats.effect.IO
import mahilo.adapters.local.Script.*
import mahilo.application.port.out.{LlmReply, LlmRequest}
import mahilo.bootstrap.TeamBrain

/** "Bộ não" giả lập cho dev team, để chạy trọn vòng review mà không cần API key.
  *
  * Nó không đọc code thật: tác giả lấy phiên bản kế tiếp từ [[DevTeamScript]], reviewer lấy
  * review soạn sẵn cho phiên bản đang nằm trên [[ReviewBoard]]. Còn lại (tool calling, hàng
  * đợi, chat_with_agent, contact_human) đều chạy thật qua lõi Mahilo như khi dùng LLM thật.
  *
  * @param thinking giả vờ "suy nghĩ" bấy lâu mỗi lượt gọi, để xem trên giao diện web kịp theo dõi
  */
final class DevTeamBrain(board: ReviewBoard, thinking: FiniteDuration = Duration.Zero):

  /** Đợt review nào đã báo người dùng. Ba reviewer trả lời gần như cùng lúc nên Author có thể
    * nhận cả ba tin trong một lần mở hộp thư; chỉ báo "xong" một lần cho mỗi đợt.
    */
  private val announced = java.util.concurrent.ConcurrentHashMap.newKeySet[Int]()

  private val authorName    = DevTeamTemplates.author.name.value
  private val reviewerNames = DevTeamTemplates.reviewers.map(_.name.value)

  def handles(agent: Option[String]): Boolean = agent.exists(a => a == authorName || reviewerNames.contains(a))

  def reply(req: LlmRequest): IO[LlmReply] =
    val t = TeamBrain.turn(req)
    IO.sleep(thinking) *> (if t.agent == authorName then author(t.fromQueue, t.lastTool.map(_._1)) else reviewer(t.agent, t.fromQueue, t.lastTool.map(_._1)))

  private def latestVersion: IO[Int] = board.get.map(_.latest.fold(0)(_.version))

  // ---------------- Author ----------------

  private def author(fromQueue: Boolean, lastTool: Option[String]): IO[LlmReply] =
    (fromQueue, lastTool) match
      // Người dùng giao việc: viết bản đầu và đẩy lên.
      case (false, None) =>
        board.get.flatMap { st =>
          st.status match
            case ReviewStatus.Idle | ReviewStatus.Approved => call("submit_code", "code" -> DevTeamScript.code(1), "changes" -> DevTeamScript.changes(1))
            case _ => say(s"Đang có đợt review dở ở v${st.latest.fold(0)(_.version)}, đợi team review xong đã nhé.")
        }
      // Vừa đẩy code: nhờ cả ba reviewer cùng lúc.
      case (_, Some("submit_code")) =>
        latestVersion.flatMap { v =>
          calls(reviewerNames.map(r => "chat_with_agent" -> Map("agent_name" -> r, "question" -> DevTeamScript.askForReview(v)))*)
        }
      case (false, Some("chat_with_agent")) =>
        latestVersion.flatMap(v => say(s"Mình đã viết xong StudentApp v$v và gửi cho ${reviewerNames.mkString(", ")} review. Xem bảng Code review bên phải nhé."))
      // Reviewer nhắn lại: xem bảng review trước khi làm gì.
      case (true, None) => call("review_status")
      case (true, Some("review_status")) =>
        board.get.flatMap { st =>
          val v = st.latest.fold(0)(_.version)
          st.status match
            case ReviewStatus.ChangesRequested =>
              call("submit_code", "code" -> DevTeamScript.code(v + 1), "changes" -> DevTeamScript.changes(v + 1))
            case ReviewStatus.Approved if announced.add(st.reviewId) => call("contact_human", "message" -> DevTeamScript.doneMessage(v))
            case ReviewStatus.Approved => say(s"v$v đã được cả team approve, mình đã báo người dùng rồi.")
            case ReviewStatus.InReview =>
              say(s"v$v: còn chờ ${st.latest.fold(List.empty[String])(st.waitingFor).mkString(", ")} review.")
            case ReviewStatus.Idle => say("Chưa có code nào trên bảng review.")
        }
      case (true, Some("chat_with_agent")) => latestVersion.flatMap(v => say(s"Đã đẩy v$v và nhờ cả team review lại."))
      case (_, Some("contact_human"))      => say("Đã báo người dùng: code đã được cả team approve.")
      case (_, Some(other))                => say(s"Xong bước $other.")

  // ---------------- Reviewer ----------------

  private def reviewer(me: String, fromQueue: Boolean, lastTool: Option[String]): IO[LlmReply] =
    lastTool match
      case None if fromQueue => call("get_code")
      case None              => say(s"Mình là $me, reviewer của team. Nhắn $authorName để bắt đầu một đợt review.")
      case Some("get_code") =>
        latestVersion.flatMap { v =>
          val r = DevTeamScript.review(me, v)
          call("post_review", "verdict" -> r.verdict.wire, "comments" -> r.comments)
        }
      case Some("post_review") =>
        latestVersion.flatMap { v =>
          val r = DevTeamScript.review(me, v)
          call("chat_with_agent", "agent_name" -> authorName, "question" -> s"${r.verdict.wire} v$v\n${r.comments}")
        }
      case Some(_) => latestVersion.flatMap(v => say(s"Đã gửi review v$v cho $authorName."))
