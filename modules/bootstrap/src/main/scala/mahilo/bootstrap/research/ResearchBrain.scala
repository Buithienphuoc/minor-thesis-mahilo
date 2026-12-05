package mahilo.bootstrap.research

import scala.concurrent.duration.*
import cats.effect.IO
import mahilo.adapters.local.Script.*
import mahilo.application.port.out.{LlmReply, LlmRequest}
import mahilo.bootstrap.TeamBrain

/** "Bộ não" giả lập cho hội đồng nghiên cứu, để chạy trọn một đề tài mà không cần API key.
  *
  * Nó không suy luận: chuyên gia lấy nội dung soạn sẵn trong [[ResearchScript]] theo giai đoạn đang chạy
  * trên [[ResearchBoard]], PI làm theo đúng dòng `NEXT` của `board_status`. Còn lại (tool calling, hàng đợi,
  * `chat_with_agent`, `contact_human`, chuyển giai đoạn) đều chạy thật qua lõi Mahilo như khi dùng LLM thật.
  *
  * @param thinking giả vờ "suy nghĩ" bấy lâu mỗi lượt, để xem trên giao diện web kịp theo dõi
  */
final class ResearchBrain(board: ResearchBoard, thinking: FiniteDuration = Duration.Zero):

  /** Các bước PI đã nhờ người (đề tài, giai đoạn, phiên bản). Bốn chuyên gia trả lời gần như cùng lúc,
    * PI đọc bảng ở mỗi tin; chỉ nhờ một lần cho mỗi bước, như LLM thật đọc được lịch sử chat của mình.
    */
  private val dispatched = java.util.concurrent.ConcurrentHashMap.newKeySet[String]()

  private val piName  = ResearchTemplates.pi.name.value
  private val members = ResearchTemplates.council.map(_.name.value).toSet

  def handles(agent: Option[String]): Boolean = agent.exists(a => a == piName || members.contains(a))

  def reply(req: LlmRequest): IO[LlmReply] =
    val t = TeamBrain.turn(req)
    val last = t.lastTool.map(_._1)
    IO.sleep(thinking) *> (
      if t.agent == piName then pi(t.fromQueue, last)
      else if t.agent == ResearchTemplates.engineer.name.value then engineer(t.fromQueue, last)
      else expert(t.agent, t.fromQueue, last)
    )

  // ---------------- PI ----------------

  private def pi(fromQueue: Boolean, lastTool: Option[String]): IO[LlmReply] =
    (fromQueue, lastTool) match
      case (false, None) =>
        board.get.flatMap { st =>
          if st.phase == ResearchPhase.Idle || st.phase == ResearchPhase.Done then
            call("open_topic", "question" -> ResearchScript.question, "deliverable" -> ResearchScript.deliverable)
          else say(s"Hội đồng đang bàn đề tài ${st.topicId} (giai đoạn ${st.phase.label}). Đợi xong đề tài này đã nhé.")
        }
      case (false, Some("open_topic")) => next
      case (false, Some("chat_with_agent")) =>
        say(s"Mình đã mở đề tài và nhờ ${ResearchTemplates.disciplines.map(_.name.value).mkString(", ")} nêu quan điểm độc lập. " +
          "Theo dõi bảng Hội đồng nghiên cứu bên phải nhé.")
      case (true, None)                    => call("board_status")
      case (true, Some("board_status"))    => next
      case (true, Some("chat_with_agent")) => say("Đã chuyển việc cho thành viên tiếp theo.")
      case (_, Some("contact_human"))      => say("Đã báo người dùng: hội đồng đã duyệt hồ sơ.")
      case (_, Some(other))                => say(s"Xong bước $other.")

  /** Làm theo dòng NEXT của bảng: nhờ người đang được chờ (một lần mỗi bước), hoặc báo người dùng khi xong. */
  private def next: IO[LlmReply] =
    board.get.flatMap { st =>
      val step = s"${st.topicId}:${st.phase.wire}:${st.latest.fold(0)(_.version)}"
      st.phase match
        case ResearchPhase.Done if dispatched.add(step) =>
          call("contact_human", "message" -> ResearchScript.doneMessage(st.latest.fold(0)(_.version)))
        case ResearchPhase.Done => say("Hội đồng đã duyệt, mình đã báo người dùng rồi.")
        case _ if st.waitingFor.nonEmpty && dispatched.add(step) =>
          val ask = s"Topic ${st.topicId}, phase '${st.phase.wire}': please ${ResearchTemplates.askTask(st)}"
          calls(st.waitingFor.map(m => "chat_with_agent" -> Map("agent_name" -> m, "question" -> ask))*)
        case _ => say(s"Giai đoạn ${st.phase.label}: còn chờ ${st.waitingFor.mkString(", ")}.")
    }

  // ---------------- Chuyên gia và người phản biện ----------------

  private def expert(me: String, fromQueue: Boolean, lastTool: Option[String]): IO[LlmReply] =
    lastTool match
      case None if fromQueue => call("read_board")
      case None              => say(s"Mình là $me trong hội đồng nghiên cứu. Nhắn $piName để mở đề tài.")
      case Some("read_board") =>
        board.get.flatMap { st =>
          if !st.waitingFor.contains(me) then say(s"Giai đoạn ${st.phase.label}: mình không có gì phải nộp.")
          else if st.phase == ResearchPhase.SignOff then
            val s = ResearchScript.signOff(me, st.latest.fold(0)(_.version))
            call("sign_off", "verdict" -> s.verdict.wire, "comments" -> s.comments)
          else call("post_contribution", "content" -> ResearchScript.contribution(me, st.phase))
        }
      case Some("post_contribution") =>
        // Giai đoạn đã có thể chuyển sau khi mình nộp: lấy giai đoạn của chính đóng góp vừa nộp.
        board.get.flatMap { st =>
          val mine = st.contributions.filter(_.member == me).lastOption
          val label = mine.fold("ý kiến")(_.phase.label)
          call("chat_with_agent", "agent_name" -> piName, "question" -> s"Đã nộp $label: ${ResearchScript.brief(mine.fold("")(_.content))}")
        }
      case Some("sign_off") =>
        board.get.flatMap { st =>
          val signed = st.artifacts.reverse.find(_.signOffs.contains(me))
          val text = signed.fold("Đã ký.")(a => s"${a.signOffs(me).verdict.wire} hồ sơ v${a.version}: ${ResearchScript.brief(a.signOffs(me).comments)}")
          call("chat_with_agent", "agent_name" -> piName, "question" -> text)
        }
      case Some(_) => say(s"Đã báo $piName.")

  // ---------------- Kỹ sư ----------------

  private def engineer(fromQueue: Boolean, lastTool: Option[String]): IO[LlmReply] =
    lastTool match
      case None if fromQueue => call("read_board")
      case None              => say(s"Mình là kỹ sư sản phẩm của hội đồng. Nhắn $piName để mở đề tài.")
      case Some("read_board") =>
        board.get.flatMap { st =>
          if st.phase != ResearchPhase.Synthesis then say(s"Giai đoạn ${st.phase.label}: chưa tới lượt mình viết hồ sơ.")
          else
            val v = st.artifacts.size + 1
            call("submit_artifact", "content" -> ResearchScript.artifact(v), "changes" -> ResearchScript.changes(v))
        }
      case Some("submit_artifact") =>
        board.get.flatMap { st =>
          val v = st.latest.fold(0)(_.version)
          call("chat_with_agent", "agent_name" -> piName, "question" -> s"Hồ sơ v$v đã nộp, mời hội đồng ký duyệt. ${ResearchScript.changes(v)}")
        }
      case Some(_) => say(s"Đã báo $piName.")
