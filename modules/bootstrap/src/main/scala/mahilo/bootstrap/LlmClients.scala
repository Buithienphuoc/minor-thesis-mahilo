package mahilo.bootstrap

import cats.effect.{IO, Resource}
import mahilo.adapters.langchain4j.{LangChain4jLlmClient, LangChain4jModels}
import mahilo.adapters.llm.anthropic.{AnthropicLlmClient, AnthropicSettings}
import mahilo.adapters.llm.openai.OpenAiCompatibleLlmClient
import mahilo.application.port.out.LlmClient

/** Dựng adapter `LlmClient` thật theo tên nhà cung cấp. `ServerMain` dùng cho LLM chung (`MAHILO_LLM`),
  * và bộ dev team dùng lại cho từng thành viên chọn LLM riêng (vd tác giả Claude, reviewer Gemini).
  *
  * LLM giả lập (`fake`) không đi qua đây: nó cần biết bộ agent nào đang chạy, nên `ServerMain` tự lắp.
  */
object LlmClients:

  def isFake(provider: String): Boolean = provider == "fake" || provider == "scripted"

  /** openai, ollama, gemini (và langchain4j, dùng preset openai) đều đi qua API kiểu OpenAI. */
  def preset(provider: String): Option[OpenAiCompatiblePreset] =
    OpenAiCompatiblePreset.byName(if provider == "langchain4j" then "openai" else provider)

  def defaultModel(provider: String): String =
    if provider == "anthropic" then "claude-opus-5-5" else preset(provider).fold("")(_.defaultModel)

  def unknownProvider(provider: String): IllegalArgumentException = IllegalArgumentException(
    s"MAHILO_LLM không hợp lệ: '$provider' (dùng ${(OpenAiCompatiblePreset.all.map(_.name) ++ List("anthropic", "langchain4j", "fake")).mkString(" | ")})"
  )

  /** API key cho một nhà cung cấp kiểu OpenAI (openai, ollama, gemini, langchain4j). */
  def apiKey(provider: String, env: String => Option[String]): IO[String] =
    IO.fromOption(preset(provider))(unknownProvider(provider))
      .flatMap(p => IO.fromEither(p.apiKey(env).left.map(IllegalStateException(_))))

  /** @param baseUrl đè URL mặc định của nhà cung cấp; `None` = URL mặc định */
  def resource(provider: String, model: String, baseUrl: Option[String], env: String => Option[String]): Resource[IO, LlmClient] =
    provider match
      case "anthropic" =>
        val key = IO.fromOption(env("ANTHROPIC_API_KEY"))(IllegalStateException("Thiếu ANTHROPIC_API_KEY (đặt trong biến môi trường hoặc file .env)"))
        val settings = AnthropicSettings(
          model = model,
          effort = env("MAHILO_LLM_EFFORT"),
          fallbacks = !env("MAHILO_LLM_FALLBACKS").contains("false")
        )
        Resource.eval(key).flatMap(k => AnthropicLlmClient.resource(settings, Some(k), env("MAHILO_ANTHROPIC_BASE_URL")))
      case "langchain4j" => Resource.eval(apiKey(provider, env)).map(k => LangChain4jLlmClient(LangChain4jModels.openAi(k, model, baseUrl)))
      case _ =>
        Resource.eval(apiKey(provider, env)).map { k =>
          val url = baseUrl.orElse(preset(provider).map(_.baseUrl)).getOrElse(OpenAiCompatiblePreset.OpenAi.baseUrl)
          val gap = env("MAHILO_LLM_MIN_INTERVAL_MS").flatMap(_.toLongOption).getOrElse(0L)
          val fallbacks = env("MAHILO_LLM_FALLBACK_MODELS").toList.flatMap(_.split(",").map(_.trim)).filter(_.nonEmpty)
          OpenAiCompatibleLlmClient(k, model, url, minInterval = scala.concurrent.duration.FiniteDuration(gap, "ms"), fallbackModels = fallbacks)
        }
