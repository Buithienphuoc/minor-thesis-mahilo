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

  test("tên provider lạ thì không có preset") {
    assertEquals(OpenAiCompatiblePreset.byName("gpt2"), None)
  }
