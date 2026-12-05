package mahilo.adapters.llm.openai

import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import scala.concurrent.duration.*
import cats.effect.IO
import mahilo.application.port.out.{LlmClient, LlmReply, LlmRequest}

/** ADAPTER cho port `LlmClient`: gọi HTTP tới bất kỳ API nào tương thích OpenAI Chat
  * Completions (OpenAI, Azure OpenAI, Ollama, vLLM, LM Studio, OpenRouter...).
  *
  * Python dùng LiteLLM để nói chuyện với nhiều provider. Trên JVM không có thư viện y
  * hệt; phần lớn provider đều có endpoint tương thích OpenAI nên một adapter là đủ.
  * Nếu cần provider không tương thích, dùng `LangChain4jLlmClient` (adapter-langchain4j).
  *
  * Gói miễn phí (Gemini) giới hạn số lời gọi mỗi phút, nên adapter:
  *  - thử lại khi gặp 429 / 5xx, chờ theo `Retry-After` hoặc `retryDelay` trong thân lỗi của Gemini, nếu không có thì
  *    chờ tăng dần (2 s, 4 s, ... tối đa 60 s), tối đa `maxRetries` lần;
  *  - giãn cách các lời gọi tới cùng một model ở cùng `baseUrl` ít nhất `minInterval` (dùng chung cho mọi client, vì
  *    giới hạn tính theo key và model chứ không theo agent);
  *  - hết lượt thử (hoặc hết quota trong ngày) thì chuyển sang model dự phòng kế tiếp trong `fallbackModels`.
  *
  * Dùng `java.net.http.HttpClient` có sẵn trong JDK để code ngắn và dễ đọc.
  */
final class OpenAiCompatibleLlmClient(
    apiKey: String,
    model: String = "gpt-4o-mini",
    baseUrl: String = "https://api.openai.com/v1",
    timeout: Duration = Duration.ofSeconds(120),
    maxRetries: Int = 6,
    minInterval: FiniteDuration = scala.concurrent.duration.Duration.Zero,
    fallbackModels: List[String] = Nil
) extends LlmClient:

  private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

  def complete(request: LlmRequest): IO[LlmReply] =
    val gemini = baseUrl.contains("generativelanguage.googleapis.com")

    def httpRequest(m: String) = HttpRequest
      .newBuilder(URI.create(s"${baseUrl.stripSuffix("/")}/chat/completions"))
      .timeout(timeout)
      .header("Content-Type", "application/json")
      .header("Authorization", s"Bearer $apiKey")
      .POST(HttpRequest.BodyPublishers.ofString(
        OpenAiJson.request(request.copy(model = None), m, Option.when(gemini)(OpenAiJson.GeminiSkipSignature)).noSpaces
      ))
      .build()

    def attempt(m: String, rest: List[String], n: Int): IO[LlmReply] =
      OpenAiCompatibleLlmClient.pace(s"$baseUrl#$m", minInterval) *>
        IO.fromCompletableFuture(IO(http.sendAsync(httpRequest(m), HttpResponse.BodyHandlers.ofString()))).flatMap { res =>
          val code = res.statusCode()
          lazy val daily = code == 429 && res.body().contains("PerDay")
          if daily then OpenAiCompatibleLlmClient.exhausted.add(s"$baseUrl#$m")
          if code / 100 == 2 then IO.fromEither(OpenAiJson.reply(res.body()).left.map(RuntimeException(_)))
          else if OpenAiCompatibleLlmClient.retryable(code) && n < maxRetries && !daily then
            val wait = OpenAiCompatibleLlmClient.retryDelay(res.headers().firstValue("retry-after").orElse(""), res.body(), n)
            IO.println(s"⏳ LLM HTTP $code ($m), thử lại sau ${wait.toSeconds}s (lần ${n + 1}/$maxRetries)") *>
              IO.sleep(wait) *> attempt(m, rest, n + 1)
          else if OpenAiCompatibleLlmClient.retryable(code) && rest.nonEmpty then
            IO.println(s"↪ LLM HTTP $code ($m${if daily then ", hết quota ngày" else ""}): chuyển sang ${rest.head}") *>
              attempt(rest.head, rest.tail, 0)
          else IO.raiseError(RuntimeException(s"LLM HTTP $code ($m): ${res.body().take(500)}"))
        }

    // Model đã hết quota ngày thì bỏ qua luôn (mỗi lần thử lại cũng tốn thời gian); hết sạch thì vẫn thử model chính.
    val chain = (request.model.getOrElse(model) :: fallbackModels).distinct
    chain.filterNot(m => OpenAiCompatibleLlmClient.exhausted.contains(s"$baseUrl#$m")) match
      case first :: rest => attempt(first, rest, 0)
      case Nil           => attempt(chain.head, Nil, 0)

object OpenAiCompatibleLlmClient:

  def retryable(code: Int): Boolean = code == 429 || code == 500 || code == 502 || code == 503 || code == 504

  /** Chờ bao lâu trước lần thử thứ `n + 1`: `Retry-After` (giây), rồi `"retryDelay": "17s"` của Gemini, rồi tăng dần. */
  def retryDelay(retryAfter: String, body: String, n: Int): FiniteDuration =
    val fromHeader = retryAfter.trim.toDoubleOption
    val fromBody   = """"retryDelay"\s*:\s*"(\d+(?:\.\d+)?)s"""".r.findFirstMatchIn(body).flatMap(_.group(1).toDoubleOption)
    fromHeader.orElse(fromBody).map(s => (math.ceil(s).toLong + 1).seconds)
      .getOrElse((2L << n.min(5)).seconds.min(60.seconds))

  private val nextSlot = ConcurrentHashMap[String, AtomicLong]()

  /** "baseUrl#model" đã báo hết quota trong ngày (429 ...PerDay). */
  private val exhausted = ConcurrentHashMap.newKeySet[String]()

  /** Giãn cách lời gọi tới cùng một URL: giữ chỗ một "khe" thời gian rồi ngủ tới khe đó. */
  private def pace(url: String, gap: FiniteDuration): IO[Unit] =
    if gap.length <= 0 then IO.unit
    else
      IO.realTime.flatMap { now =>
        val slot = nextSlot.computeIfAbsent(url, _ => AtomicLong(0L))
        val at   = slot.getAndUpdate(prev => math.max(prev, now.toMillis) + gap.toMillis)
        val wait = math.max(at, now.toMillis) - now.toMillis
        IO.sleep(wait.millis)
      }
