package mahilo.bootstrap

/** Cấu hình sẵn cho các dịch vụ nói chuyện bằng API kiểu OpenAI Chat Completions.
  *
  * Cùng một adapter `OpenAiCompatibleLlmClient` gọi được OpenAI, Ollama (model chạy trên
  * máy, miễn phí) hay Gemini (có gói miễn phí, không cần thẻ). Khác nhau chỉ ở URL, model
  * mặc định và biến chứa key, nên gom vào đây để `.env` chỉ cần ghi `MAHILO_LLM=ollama`.
  *
  * `MAHILO_LLM_MODEL` và `MAHILO_LLM_BASE_URL` (nếu có) luôn đè lên giá trị mặc định.
  *
  * @param keyVar      biến môi trường chứa API key
  * @param keyFallback key dùng khi không có biến đó; `None` = bắt buộc phải có key.
  *                    Ollama không kiểm tra key nhưng API vẫn cần một chuỗi bất kỳ.
  */
final case class OpenAiCompatiblePreset(
    name: String,
    baseUrl: String,
    defaultModel: String,
    keyVar: String,
    keyFallback: Option[String],
    keyHint: String
):
  def model(env: String => Option[String]): String = env("MAHILO_LLM_MODEL").getOrElse(defaultModel)

  def url(env: String => Option[String]): String =
    env("MAHILO_LLM_BASE_URL").orElse(ownUrl(env)).getOrElse(baseUrl)

  /** URL riêng của nhà cung cấp này, đọc từ `MAHILO_<TÊN>_BASE_URL` (vd `MAHILO_OLLAMA_BASE_URL`).
    * Dùng khi trộn nhiều nhà cung cấp: `MAHILO_LLM_BASE_URL` chỉ áp cho `MAHILO_LLM`, còn agent chọn
    * nhà cung cấp khác (vd `MAHILO_RESEARCH_CS_LLM=ollama` khi `MAHILO_LLM=gemini`) lấy URL ở đây.
    */
  def ownUrl(env: String => Option[String]): Option[String] =
    env(s"MAHILO_${name.toUpperCase}_BASE_URL").map(_.trim).filter(_.nonEmpty)

  /** Model dự phòng của nhà cung cấp này: `MAHILO_<TÊN>_FALLBACK_MODELS`, không có thì `MAHILO_LLM_FALLBACK_MODELS`.
    * Biến riêng giúp model dự phòng của Gemini không bị đem đi gọi Ollama khi trộn hai nhà cung cấp.
    */
  def fallbackModels(env: String => Option[String]): List[String] =
    env(s"MAHILO_${name.toUpperCase}_FALLBACK_MODELS").orElse(env("MAHILO_LLM_FALLBACK_MODELS"))
      .toList.flatMap(_.split(",").map(_.trim)).filter(_.nonEmpty)

  def apiKey(env: String => Option[String]): Either[String, String] =
    env(keyVar).orElse(keyFallback).toRight(s"Thiếu $keyVar cho MAHILO_LLM=$name. $keyHint")

object OpenAiCompatiblePreset:

  val OpenAi: OpenAiCompatiblePreset = OpenAiCompatiblePreset(
    name = "openai",
    baseUrl = "https://api.openai.com/v1",
    defaultModel = "gpt-4o-mini",
    keyVar = "OPENAI_API_KEY",
    keyFallback = None,
    keyHint = "Không có thẻ thanh toán? Dùng MAHILO_LLM=ollama (chạy trên máy) hoặc MAHILO_LLM=fake (giả lập)."
  )

  /** Ollama (https://ollama.com): chạy model trên máy mình, không cần key, không tốn tiền.
    * `qwen2.5:3b` (~2 GB) là model nhỏ nhất vẫn gọi tool ổn; máy mạnh thì dùng `qwen3` hoặc `llama3.1`.
    */
  val Ollama: OpenAiCompatiblePreset = OpenAiCompatiblePreset(
    name = "ollama",
    baseUrl = "http://localhost:11434/v1",
    defaultModel = "qwen2.5:3b",
    keyVar = "OLLAMA_API_KEY",
    keyFallback = Some("ollama"),
    keyHint = ""
  )

  /** Google Gemini qua endpoint tương thích OpenAI. Key lấy miễn phí ở https://aistudio.google.com/apikey. */
  val Gemini: OpenAiCompatiblePreset = OpenAiCompatiblePreset(
    name = "gemini",
    baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
    defaultModel = "gemini-flash-latest",
    keyVar = "GEMINI_API_KEY",
    keyFallback = None,
    keyHint = "Lấy key miễn phí (không cần thẻ) ở https://aistudio.google.com/apikey"
  )

  val all: List[OpenAiCompatiblePreset] = List(OpenAi, Ollama, Gemini)

  def byName(name: String): Option[OpenAiCompatiblePreset] = all.find(_.name == name)
