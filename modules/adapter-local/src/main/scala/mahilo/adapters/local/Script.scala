package mahilo.adapters.local

import cats.effect.IO
import mahilo.application.port.out.{LlmReply, LlmRequest}
import mahilo.domain.conversation.{ChatMessage, ToolCall}

/** Vài hàm giúp viết kịch bản cho [[ScriptedLlmClient]] dễ đọc. */
object Script:
  /** Tên agent đang "suy nghĩ" (đọc từ system prompt: "... and name <x> in a multi-agent system"). */
  def agentName(req: LlmRequest): Option[String] =
    req.messages.collect { case ChatMessage.System(c) => c }.lastOption.flatMap { c =>
      """and name (\S+) in a multi-agent""".r.findFirstMatchIn(c).map(_.group(1))
    }

  /** Tin cuối cùng của lượt hiện tại. */
  def last(req: LlmRequest): Option[ChatMessage] = req.messages.lastOption

  /** Nội dung tin `User` gần nhất (tin vừa tới trong lượt này). */
  def lastUserText(req: LlmRequest): String =
    req.messages.collect { case ChatMessage.User(c) => c }.lastOption.getOrElse("")

  def say(text: String): IO[LlmReply] = IO.pure(LlmReply(Some(text)))

  private val counter = java.util.concurrent.atomic.AtomicInteger(0)

  /** Một lời gọi tool. */
  def call(tool: String, args: (String, String)*): IO[LlmReply] = calls(tool -> args.toMap)

  /** Nhiều lời gọi tool trong cùng một câu trả lời (LLM thật cũng làm vậy, vd hỏi 3 agent một lúc). */
  def calls(requests: (String, Map[String, String])*): IO[LlmReply] =
    IO.pure(LlmReply(None, requests.toList.map((tool, args) => toolCall(tool, args.toList))))

  private def toolCall(tool: String, args: List[(String, String)]): ToolCall =
    val id   = s"call_${counter.incrementAndGet()}"
    val json = args.map((k, v) => s"${jsonString(k)}:${jsonString(v)}").mkString("{", ",", "}")
    ToolCall(id, tool, args.toMap, json)

  /** Chuỗi JSON hợp lệ cả khi giá trị có xuống dòng, dấu nháy, backslash (vd một đoạn code). */
  private def jsonString(s: String): String =
    val sb = StringBuilder("\"")
    s.foreach {
      case '"'  => sb ++= "\\\""
      case '\\' => sb ++= "\\\\"
      case '\n' => sb ++= "\\n"
      case '\r' => sb ++= "\\r"
      case '\t' => sb ++= "\\t"
      case c if c < ' ' => sb ++= f"\\u${c.toInt}%04x"
      case c    => sb += c
    }
    (sb += '"').result()
