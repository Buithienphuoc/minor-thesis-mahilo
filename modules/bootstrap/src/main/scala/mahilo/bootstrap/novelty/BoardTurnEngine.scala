package mahilo.bootstrap.novelty

import cats.effect.IO
import mahilo.application.port.out.{AgentEngine, AgentTurn, TurnResult}
import mahilo.domain.conversation.{ChatMessage, ToolCall}

/** Engine cho thành viên hội đồng thẩm định khi chạy LLM thật: MỘT lời gọi LLM mỗi lượt.
  *
  * Chạy thật lần đầu với Gemini (vòng lặp tool thường) cho thấy hai vấn đề: (1) agent đôi khi viết xong ý kiến rồi kết
  * thúc lượt mà quên gọi `post_contribution`, bảng đứng mãi; (2) mỗi lượt tốn 3–4 lời gọi (read_board, post, nhắn Chair,
  * câu kết) trong khi gói miễn phí chỉ có ~20 lời gọi mỗi model mỗi ngày.
  *
  * Engine này làm phần "thủ tục" bằng code: đưa gói bằng chứng + bảng + việc cần làm vào lượt, gọi LLM đúng một lần
  * (không tool), rồi tự nộp câu trả lời lên bảng và, nếu mình là người nộp cuối, nhắn Chair. Mọi thứ vẫn đi qua
  * `turn.executeTool` nên tin nhắn tới Chair đi qua broker của Mahilo như mọi `chat_with_agent` khác. Nội dung nộp lên
  * bảng là nguyên văn câu trả lời của LLM.
  *
  * @param inner engine gọi LLM (thường là `ToolLoopEngine` của model được gán cho ghế này)
  */
final class BoardTurnEngine(inner: AgentEngine, board: NoveltyBoard, me: String) extends AgentEngine:

  private val chair = NoveltyCouncil.chair.name.value
  private val ids   = java.util.concurrent.atomic.AtomicLong(0)

  def run(turn: AgentTurn): IO[TurnResult] =
    board.get.flatMap { st =>
      if !st.waitingFor.contains(me) then
        val text = s"Giai đoạn ${st.phaseId}: mình không có gì phải nộp."
        IO.pure(TurnResult(Some(text), Vector(ChatMessage.Assistant(Some(text), Nil)), stoppedEarly = false))
      else
        val incoming = turn.messages.collect { case ChatMessage.User(c) => c }.lastOption.getOrElse("")
        val system   = turn.messages.collect { case m: ChatMessage.System => m }
        ask(turn, system, st, incoming, retry = false).flatMap { reply =>
          submit(turn, st, reply).flatMap {
            case Right(out) => notify(turn, st, out).as(reply)
            case Left(err) =>
              // Sai khuôn (vd thiếu dòng VERDICT): hỏi lại đúng một lần, nói rõ lỗi.
              ask(turn, system, st, s"$incoming\n\nYour previous reply was rejected: $err", retry = true).flatMap { again =>
                submit(turn, st, again).flatMap {
                  case Right(out) => notify(turn, st, out).as(again)
                  case Left(err2) => IO.println(s"[novelty] $me: không nộp được ($err2)").as(again)
                }
              }
          }
        }.map(reply => TurnResult(Some(reply), Vector(ChatMessage.Assistant(Some(reply), Nil)), stoppedEarly = false))
    }

  private def ask(turn: AgentTurn, system: List[ChatMessage], st: NoveltyState, incoming: String, retry: Boolean): IO[String] =
    val user = List(
      EvidencePack.text,
      "---",
      NoveltyCouncil.render(st),
      "---",
      s"MESSAGE FROM ${chair.toUpperCase}: ${incoming.linesIterator.mkString(" ").take(1500)}",
      s"YOUR TASK: ${NoveltyCouncil.taskFor(st, me)}",
      NoveltyCouncil.replyFormat(st.stage)
    ).mkString("\n\n")
    inner.run(turn.copy(messages = system :+ ChatMessage.User(user), tools = Nil, maxIterations = 1))
      .map(_.reply.map(_.trim).filter(_.nonEmpty).getOrElse(""))

  /** Nộp câu trả lời bằng tool của bảng (qua `executeTool`, như agent tự gọi). */
  private def submit(turn: AgentTurn, st: NoveltyState, reply: String): IO[Either[String, String]] =
    if reply.isEmpty then IO.pure(Left("empty reply"))
    else st.stage match
      case s if s.isDiscussion => tool(turn, "post_contribution", "content" -> reply).map(check)
      case NoveltyStage.Synthesis =>
        val (changes, body) = NoveltyCouncil.splitChanges(reply)
        if !body.contains("## 1.") then IO.pure(Left("the dossier must use the sections '## 1. ...' to '## 8. ...'"))
        else tool(turn, "submit_dossier", "content" -> body, "changes" -> changes).map(check)
      case NoveltyStage.SignOff =>
        NoveltyCouncil.splitVerdict(reply) match
          case None => IO.pure(Left("the FIRST line must be exactly 'VERDICT: APPROVE' or 'VERDICT: OBJECT'"))
          case Some((verdict, comments)) => tool(turn, "sign_off", "verdict" -> verdict, "comments" -> comments).map(check)
      case _ => IO.pure(Left(s"nothing to do in phase ${st.phaseId}"))

  private def check(out: String): Either[String, String] = if out.startsWith("Error") then Left(out) else Right(out)

  /** Người nộp cuối (bảng nói "Now tell") nhắn Chair qua broker của Mahilo. */
  private def notify(turn: AgentTurn, st: NoveltyState, toolResult: String): IO[Unit] =
    if !toolResult.contains("Now tell") then IO.unit
    else tool(turn, "chat_with_agent", "agent_name" -> chair,
      "question" -> s"$me: mình là người nộp cuối của giai đoạn '${st.phaseId}'. Mời Chair xem board_status.").void

  private def tool(turn: AgentTurn, name: String, args: (String, String)*): IO[String] =
    val json = io.circe.Json.obj(args.map((k, v) => k -> io.circe.Json.fromString(v))*).noSpaces
    turn.executeTool(ToolCall(s"board_${me}_${ids.incrementAndGet()}", name, args.toMap, json))
