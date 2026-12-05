package mahilo.bootstrap

/** Lựa chọn LLM ghi gọn trong một biến: `provider` hoặc `provider:model`.
  * Chỉ tách ở dấu `:` đầu tiên, vì tên model của Ollama cũng có `:` (vd `ollama:qwen2.5:3b`).
  */
final case class LlmChoice(provider: String, model: Option[String]):
  def label: String = model.fold(provider)(m => s"$provider · $m")

object LlmChoice:
  def parse(text: String): Option[LlmChoice] =
    text.trim match
      case "" => None
      case t =>
        t.split(":", 2) match
          case Array(p, m) if m.trim.nonEmpty => Some(LlmChoice(p.trim.toLowerCase, Some(m.trim)))
          case parts                          => Some(LlmChoice(parts(0).trim.toLowerCase, None))
