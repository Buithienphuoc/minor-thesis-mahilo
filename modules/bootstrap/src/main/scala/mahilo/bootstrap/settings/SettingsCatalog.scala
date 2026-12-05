package mahilo.bootstrap.settings

/** Các biến `.env` được phép chỉnh trên giao diện web. `PORT` và `MAHILO_DB` cố ý không có:
  * đổi chúng lúc đang chạy sẽ làm chính trang web mất kết nối hoặc mất dữ liệu.
  */
object SettingsCatalog:

  private val Llm    = "LLM"
  private val Keys   = "API key"
  private val Agents = "Agent"
  private val Other  = "Khác"
  private val DevTeam = "Dev team"
  private val Research = "Hội đồng nghiên cứu"

  /** Mỗi thành viên dev team có thể dùng một LLM khác nhau, như mỗi người trong team dùng một AI riêng. */
  private def devTeamLlm(key: String, label: String, who: String): SettingField =
    SettingField(key, label, DevTeam, SettingKind.Text,
      s"$who Dạng provider[:model], vd anthropic, openai:gpt-4o-mini, gemini, ollama:qwen2.5:3b. Bỏ trống = dùng MAHILO_LLM.")

  /** Mỗi thành viên hội đồng nghiên cứu có thể dùng một LLM khác nhau, để góc nhìn thật sự độc lập. */
  private def researchLlm(key: String, label: String, who: String): SettingField =
    SettingField(key, label, Research, SettingKind.Text,
      s"$who Dạng provider[:model], vd anthropic, openai:gpt-4o-mini, gemini, ollama:qwen2.5:3b. Bỏ trống = dùng MAHILO_LLM.")

  val fields: List[SettingField] = List(
    SettingField("MAHILO_LLM", "Nhà cung cấp LLM", Llm, SettingKind.Choice,
      "fake = giả lập theo kịch bản (không key, không mạng). ollama = model chạy trên máy. gemini = gói miễn phí của Google.",
      List("fake", "ollama", "gemini", "anthropic", "openai", "langchain4j"), "openai"),
    SettingField("MAHILO_LLM_MODEL", "Model", Llm, SettingKind.Text,
      "Bỏ trống = mặc định theo nhà cung cấp (qwen2.5:3b, gemini-flash-latest, claude-opus-5-5, gpt-4o-mini)."),
    SettingField("MAHILO_LLM_BASE_URL", "Base URL", Llm, SettingKind.Text,
      "Chỉ cần khi đổi địa chỉ mặc định, vd Ollama ở máy khác: http://192.168.1.10:11434/v1"),
    SettingField("MAHILO_LLM_EFFORT", "Mức suy nghĩ (Claude)", Llm, SettingKind.Choice,
      "Chỉ dùng với anthropic. Bỏ trống = mặc định của model.", List("", "low", "medium", "high", "xhigh", "max")),
    SettingField("MAHILO_LLM_FALLBACKS", "Model dự phòng (Claude)", Llm, SettingKind.Choice,
      "Khi Claude từ chối vì bộ lọc an toàn thì thử lại bằng model dự phòng.", List("true", "false"), "true"),
    SettingField("ANTHROPIC_API_KEY", "Anthropic API key", Keys, SettingKind.Secret, "Cho anthropic."),
    SettingField("OPENAI_API_KEY", "OpenAI API key", Keys, SettingKind.Secret, "Cho openai và langchain4j."),
    SettingField("GEMINI_API_KEY", "Gemini API key", Keys, SettingKind.Secret, "Lấy miễn phí ở https://aistudio.google.com/apikey"),
    SettingField("MAHILO_EXAMPLE", "Bộ agent", Agents, SettingKind.Choice,
      "all = tất cả agent mẫu. dispatcher = Dispatcher, Plumber, Mold specialist. team = Sales, Marketing, Product. " +
        "devteam = Author viết code, 3 reviewer review tới khi cùng approve. " +
        "research = hội đồng nghiên cứu liên ngành (PI, vật lý, hoá, thiên văn, CNTT, phản biện, kỹ sư) biến lý thuyết thành hồ sơ sản phẩm.",
      List("all", "dispatcher", "team", "devteam", "research"), "all"),
    SettingField("MAHILO_ENGINE", "Engine mặc định", Agents, SettingKind.Choice,
      "Engine cho các agent của bộ dispatcher.", List("native", "langgraph4j"), "native"),
    devTeamLlm("MAHILO_DEVTEAM_AUTHOR_LLM", "LLM của Author", "Tác giả viết code."),
    devTeamLlm("MAHILO_DEVTEAM_BUGS_LLM", "LLM của BugReviewer", "Reviewer soi bug và tính đúng."),
    devTeamLlm("MAHILO_DEVTEAM_DESIGN_LLM", "LLM của DesignReviewer", "Reviewer soi clean code và thiết kế."),
    devTeamLlm("MAHILO_DEVTEAM_SECURITY_LLM", "LLM của SecurityReviewer", "Reviewer soi bảo mật và test."),
    researchLlm("MAHILO_RESEARCH_PI_LLM", "LLM của PI", "Chủ nhiệm đề tài, điều phối hội đồng."),
    researchLlm("MAHILO_RESEARCH_PHYSICIST_LLM", "LLM của Physicist", "Nhà vật lý."),
    researchLlm("MAHILO_RESEARCH_CHEMIST_LLM", "LLM của Chemist", "Nhà hoá học."),
    researchLlm("MAHILO_RESEARCH_ASTRONOMER_LLM", "LLM của Astronomer", "Nhà thiên văn."),
    researchLlm("MAHILO_RESEARCH_CS_LLM", "LLM của ComputerScientist", "Nhà khoa học máy tính."),
    researchLlm("MAHILO_RESEARCH_SKEPTIC_LLM", "LLM của Skeptic", "Người phản biện."),
    researchLlm("MAHILO_RESEARCH_ENGINEER_LLM", "LLM của Engineer", "Kỹ sư sản phẩm, viết hồ sơ."),
    SettingField("MAHILO_POLICIES", "Policy bật sẵn", Other, SettingKind.Text, "Vd: anti_loop,message_length"),
    SettingField("MAHILO_PYDANTICAI_URL", "PydanticAI URL", Other, SettingKind.Text,
      "Bật engine PydanticAI (service Python), vd http://localhost:8001"),
    SettingField("MAHILO_SECRET_KEY", "Khoá ký HMAC", Other, SettingKind.Secret, "Bật ký HMAC cho tin giữa các agent.")
  )

  def byKey(key: String): Option[SettingField] = fields.find(_.key == key)
