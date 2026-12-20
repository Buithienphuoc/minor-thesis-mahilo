package mahilo.bootstrap

import munit.FunSuite

/** Chọn LLM miễn phí qua `.env`: preset phải cho đúng URL, model và key. */
class OpenAiCompatiblePresetSpec extends FunSuite:

  private def envOf(pairs: (String, String)*): String => Option[String] = pairs.toMap.get

  test("ollama: không cần key, mặc định chạy trên máy với model nhỏ gọi được tool") {
    val p = OpenAiCompatiblePreset.byName("ollama").get
    val env = envOf()
    assertEquals(p.url(env), "http://localhost:11434/v1")
    assertEquals(p.model(env), "qwen2.5:3b")
    assertEquals(p.apiKey(env), Right("ollama"))
  }

  test("MAHILO_LLM_MODEL và MAHILO_LLM_BASE_URL đè giá trị mặc định") {
    val p = OpenAiCompatiblePreset.Ollama
    val env = envOf("MAHILO_LLM_MODEL" -> "llama3.2", "MAHILO_LLM_BASE_URL" -> "http://192.168.1.5:11434/v1")
    assertEquals(p.model(env), "llama3.2")
    assertEquals(p.url(env), "http://192.168.1.5:11434/v1")
  }

  test("gemini và openai bắt buộc có key; thiếu thì báo lỗi kèm hướng dẫn") {
    val gemini = OpenAiCompatiblePreset.Gemini
    assertEquals(gemini.apiKey(envOf("GEMINI_API_KEY" -> "AIza-x")), Right("AIza-x"))
    assert(gemini.apiKey(envOf()).left.exists(_.contains("GEMINI_API_KEY")))
    assert(OpenAiCompatiblePreset.OpenAi.apiKey(envOf()).left.exists(_.contains("MAHILO_LLM=ollama")))
  }

  test("MAHILO_<TÊN>_BASE_URL: URL riêng cho từng nhà cung cấp khi trộn Ollama và Gemini") {
    val env = envOf("MAHILO_OLLAMA_BASE_URL" -> "http://portfolio-ollama/v1")
    assertEquals(OpenAiCompatiblePreset.Ollama.ownUrl(env), Some("http://portfolio-ollama/v1"))
    assertEquals(OpenAiCompatiblePreset.Ollama.url(env), "http://portfolio-ollama/v1")
    assertEquals(OpenAiCompatiblePreset.Gemini.ownUrl(env), None)
    assertEquals(OpenAiCompatiblePreset.Gemini.url(env), "https://generativelanguage.googleapis.com/v1beta/openai")
    // MAHILO_LLM_BASE_URL vẫn thắng, vì nó là URL của chính MAHILO_LLM
    val both = envOf("MAHILO_OLLAMA_BASE_URL" -> "http://a/v1", "MAHILO_LLM_BASE_URL" -> "http://b/v1")
    assertEquals(OpenAiCompatiblePreset.Ollama.url(both), "http://b/v1")
  }

  test("model dự phòng riêng từng nhà cung cấp không lẫn sang nhà cung cấp khác") {
    val env = envOf("MAHILO_GEMINI_FALLBACK_MODELS" -> "gemini-3-flash-preview, gemini-flash-lite-latest")
    assertEquals(OpenAiCompatiblePreset.Gemini.fallbackModels(env), List("gemini-3-flash-preview", "gemini-flash-lite-latest"))
    assertEquals(OpenAiCompatiblePreset.Ollama.fallbackModels(env), Nil)
    val global = envOf("MAHILO_LLM_FALLBACK_MODELS" -> "x,y")
    assertEquals(OpenAiCompatiblePreset.Ollama.fallbackModels(global), List("x", "y"))
  }

  test("tên provider lạ thì không có preset") {
    assertEquals(OpenAiCompatiblePreset.byName("gpt2"), None)
  }
