package mahilo.bootstrap

import cats.effect.{Deferred, ExitCode, IO, IOApp, Resource}
import cats.syntax.all.*
import dev.langchain4j.model.chat.ChatModel
import mahilo.adapters.http.{HttpServer, WebSocketHumanGateway}
import mahilo.adapters.langchain4j.{ChatModelFromLlmClient, LangChain4jLlmClient, LangChain4jModels, LangGraph4jEngine}
import mahilo.adapters.llm.anthropic.{AnthropicLlmClient, AnthropicSettings}
import mahilo.adapters.llm.openai.OpenAiCompatibleLlmClient
import mahilo.adapters.local.{HmacEnvelopeSigner, InMemoryTelemetry}
import mahilo.adapters.persistence.sqlite.{SqliteMessageStore, SqliteSessionRepository}
import mahilo.adapters.remote.{RemoteAgentEngine, RemoteEngineRoutes, RemoteTurnRegistry}
import mahilo.application.{Mahilo, MahiloConfig, MahiloPorts}
import mahilo.application.port.out.{AgentEngine, EnvelopeSigner, LlmClient}
import mahilo.application.service.AgentDefinition
import mahilo.bootstrap.settings.{RunningSetup, SettingsRoutes, SettingsStore}
import mahilo.bootstrap.templates.{CentralizedTemplates, TeamOfAgentsTemplates}
import mahilo.domain.AgentName

/** COMPOSITION ROOT cho server thật. Python: `run_server.py` của từng ví dụ, `control_plane.py`.
  *
  * Đây là nơi DUY NHẤT biết hết các adapter. Đổi công nghệ = sửa vài dòng ở đây, lõi
  * không đổi. Cấu hình bằng biến môi trường:
  *
  *   MAHILO_EXAMPLE      all (mặc định: mọi agent mẫu) | dispatcher | team   — chọn bộ agent (xem docs/user-guide.md)
  *   MAHILO_LLM          openai (mặc định) | anthropic (Claude) | langchain4j
  *                       | ollama (model chạy trên máy, miễn phí) | gemini (gói miễn phí của Google)
  *                       | fake hoặc scripted (không cần key, không cần mạng, "bộ não" giả lập)
  *   MAHILO_ENGINE       native (mặc định) | langgraph4j   — engine mặc định cho agent (ví dụ dispatcher)
  *   OPENAI_API_KEY      key cho openai/langchain4j
  *   ANTHROPIC_API_KEY   key cho anthropic
  *   GEMINI_API_KEY      key cho gemini
  *   MAHILO_LLM_MODEL    mặc định: gpt-4o-mini (openai) / claude-opus-5-5 (anthropic) / qwen2.5:3b (ollama)
  *                       / gemini-flash-latest (gemini). Xem `OpenAiCompatiblePreset`.
  *   MAHILO_LLM_EFFORT   (anthropic) low | medium | high | xhigh | max; bỏ trống = mặc định của model
  *   MAHILO_LLM_FALLBACKS (anthropic) true (mặc định) | false: tự chuyển model dự phòng khi Claude từ chối
  *   MAHILO_LLM_BASE_URL đè URL mặc định của preset (vLLM, LM Studio, Ollama ở máy khác...)
  *   MAHILO_DB           file SQLite, mặc định mahilo.db
  *   MAHILO_SECRET_KEY   bật ký HMAC cho phong bì
  *   MAHILO_POLICIES     danh sách policy chuẩn cần bật, vd "anti_loop,message_length"
  *   PORT                mặc định 8000
  *   MAHILO_ADMIN_TOKEN  cho phép đổi cấu hình qua /api/settings từ máy khác (mặc định chỉ từ chính máy chạy server)
  *
  *   MAHILO_PYDANTICAI_URL    bật engine PydanticAI (service Python), vd http://localhost:8001
  *   MAHILO_PYDANTICAI_AGENTS agent nào dùng engine đó; mặc định "plumber" (dispatcher) / "ProductAgent" (team)
  *   MAHILO_PUBLIC_URL        URL engine dùng để gọi ngược về Mahilo, mặc định http://localhost:PORT
  *
  * Các biến này cũng đọc được từ file `.env` ở thư mục chạy (xem `DotEnv` và `.env.example`).
  * Trang Settings của giao diện web (http://localhost:PORT/ui/) chỉnh được phần lớn các biến trên;
  * lựa chọn ở đó lưu vào `.env.local` và được ưu tiên hơn cả biến môi trường lẫn `.env`.
  */
object ServerMain extends IOApp:

  /** File lưu lựa chọn trên trang Settings của giao diện web (ghi đè `.env`). */
  private val uiSettingsFile = sys.env.getOrElse("MAHILO_UI_SETTINGS_FILE", ".env.local")

  def run(args: List[String]): IO[ExitCode] =
    SettingsStore.load(uiSettingsFile, sys.env.getOrElse("MAHILO_ENV_FILE", ".env"), sys.env).flatMap(serve(_, None))

  /** Chạy server cho tới khi trang Settings yêu cầu khởi động lại, rồi chạy lại với cấu hình mới
    * (cùng tiến trình, cùng cổng). Nếu cấu hình không khởi động được (vd thiếu API key), tạm chạy
    * bằng LLM giả lập và báo lỗi trên giao diện web, để vẫn vào được Settings mà sửa.
    *
    * @param safeMode lỗi của lần khởi động trước, nếu đang chạy tạm bằng LLM giả lập
    */
  private def serve(store: SettingsStore, safeMode: Option[String]): IO[ExitCode] =
    for
      restart <- Deferred[IO, Unit]
      lookup  <- store.snapshot
      env      = safeMode.fold(lookup)(_ => (k: String) => if k == "MAHILO_LLM" then Some("fake") else lookup(k))
      outcome <- app(env, store, safeMode, restart.complete(()).void)
                   .use(_ => IO.println("Mahilo-Scala đang chạy. Ctrl+C để dừng.") *> restart.get)
                   .attempt
      code    <- outcome match
                   case Right(_) =>
                     IO.println("\n↻ Khởi động lại với cấu hình mới từ trang Settings...\n") *> serve(store, None)
                   case Left(e) if safeMode.isEmpty =>
                     val reason = Option(e.getMessage).getOrElse(e.getClass.getSimpleName)
                     IO.println(s"⚠️  Không khởi động được với cấu hình hiện tại: $reason\n" +
                       "   Tạm chạy bằng MAHILO_LLM=fake. Mở giao diện web (/ui/) → Settings để sửa.") *>
                       serve(store, Some(reason))
                   case Left(e) => IO.raiseError(e)
    yield code

  /** @param env      tra cứu cấu hình: trang Settings > biến môi trường > `.env` (xem `SettingsStore`)
    * @param restart  gọi để khởi động lại server với cấu hình mới
    */
  private def app(env: String => Option[String], settingsStore: SettingsStore, safeMode: Option[String], restart: IO[Unit]): Resource[IO, Unit] =
    val example  = env("MAHILO_EXAMPLE").getOrElse("all")
    val provider = env("MAHILO_LLM").getOrElse("openai").trim.toLowerCase
    val port     = env("PORT").flatMap(_.toIntOption).getOrElse(8000)
    val dbPath   = env("MAHILO_DB").getOrElse("mahilo.db")
    val scripted = provider == "scripted" || provider == "fake"
    // openai, ollama, gemini (và langchain4j, dùng preset openai) đều đi qua API kiểu OpenAI.
    val preset   = OpenAiCompatiblePreset.byName(if provider == "langchain4j" then "openai" else provider)
    val model    = env("MAHILO_LLM_MODEL").getOrElse(if provider == "anthropic" then "claude-opus-5-5" else preset.fold("")(_.defaultModel))
    val baseUrl  = preset.map(_.url(env))

    def requireKey: IO[String] =
      IO.fromOption(preset)(unknownProvider).flatMap(p => IO.fromEither(p.apiKey(env).left.map(IllegalStateException(_))))

    def unknownProvider = IllegalArgumentException(
      s"MAHILO_LLM không hợp lệ: '$provider' (dùng ${(OpenAiCompatiblePreset.all.map(_.name) ++ List("anthropic", "langchain4j", "fake")).mkString(" | ")})"
    )

    // ---- Port LlmClient ----
    val llm: Resource[IO, LlmClient] = provider match
      case _ if scripted => Resource.pure(DemoBrain.llm)
      case "anthropic" =>
        val key = IO.fromOption(env("ANTHROPIC_API_KEY"))(IllegalStateException("Thiếu ANTHROPIC_API_KEY (đặt trong biến môi trường hoặc file .env)"))
        val settings = AnthropicSettings(
          model = model,
          effort = env("MAHILO_LLM_EFFORT"),
          fallbacks = !env("MAHILO_LLM_FALLBACKS").contains("false")
        )
        Resource.eval(key).flatMap(k => AnthropicLlmClient.resource(settings, Some(k), env("MAHILO_ANTHROPIC_BASE_URL")))
      case "langchain4j" => Resource.eval(requireKey).map(k => LangChain4jLlmClient(LangChain4jModels.openAi(k, model, baseUrl)))
      case _ =>
        Resource.eval(requireKey).map(k => OpenAiCompatibleLlmClient(k, model, baseUrl.getOrElse(OpenAiCompatiblePreset.OpenAi.baseUrl)))

    // ---- Engine LangGraph4j: cần một ChatModel của LangChain4j ----
    def langGraphEngine(llm: LlmClient): Resource[IO, AgentEngine] =
      val chatModel: Resource[IO, ChatModel] =
        // Claude và bộ não giả lập: bọc chính LlmClient thành ChatModel của LangChain4j.
        if scripted || provider == "anthropic" then ChatModelFromLlmClient.resource(llm)
        else Resource.eval(requireKey).map(k => LangChain4jModels.openAi(k, model, baseUrl))
      chatModel.flatMap(LangGraph4jEngine.resource(_))

    // ---- Engine PydanticAI (service Python, qua REST) ----
    def pydanticAiEngine(registry: RemoteTurnRegistry): Option[AgentEngine] =
      env("MAHILO_PYDANTICAI_URL").map(url =>
        RemoteAgentEngine(url, env("MAHILO_PUBLIC_URL").getOrElse(s"http://localhost:$port"), registry)
      )

    def pydanticAiAgents(default: String): Set[String] =
      env("MAHILO_PYDANTICAI_AGENTS").getOrElse(default).split(",").map(_.trim).filter(_.nonEmpty).toSet

    // ---- Chọn ví dụ ----
    def teamExample(llm: LlmClient, registry: RemoteTurnRegistry): Resource[IO, Example] =
      // control_plane.py: Product = PydanticAI, Marketing = LangGraph, Sales = BaseAgent.
      langGraphEngine(llm).evalMap { marketing =>
        val remote  = pydanticAiEngine(registry).filter(_ => pydanticAiAgents("ProductAgent").contains("ProductAgent"))
        val warning =
          if remote.isEmpty then IO.println("⚠️  Chưa đặt MAHILO_PYDANTICAI_URL: ProductAgent tạm chạy bằng engine gốc.")
          else IO.unit
        warning.as(Example(TeamOfAgentsTemplates.definitions(Some(marketing), remote), TeamOfAgentsTemplates.startActive))
      }

    def dispatcherExample(llm: LlmClient, registry: RemoteTurnRegistry): Resource[IO, Example] =
      val default: Resource[IO, Option[AgentEngine]] =
        if env("MAHILO_ENGINE").contains("langgraph4j") then langGraphEngine(llm).map(Some(_)) else Resource.pure(None)
      default.map { engineOpt =>
        val remoteNames = pydanticAiAgents("plumber")
        val remote      = pydanticAiEngine(registry)
        val agents = CentralizedTemplates.all.map { spec =>
          val e = remote.filter(_ => remoteNames.contains(spec.name.value)).orElse(engineOpt)
          AgentDefinition(spec, engine = e)
        }
        Example(agents, List(CentralizedTemplates.dispatcher.name))
      }

    def buildExample(llm: LlmClient, registry: RemoteTurnRegistry): Resource[IO, Example] = example match
      case "team"       => teamExample(llm, registry)
      case "dispatcher" => dispatcherExample(llm, registry)
      // Cả hai bộ cùng lúc: tiện để thử trên giao diện web (mỗi agent một tab).
      case "all" =>
        for
          d <- dispatcherExample(llm, registry)
          t <- teamExample(llm, registry)
        yield Example(d.agents ++ t.agents, d.startActive ++ t.startActive)
      case other =>
        Resource.eval(IO.raiseError(IllegalArgumentException(s"MAHILO_EXAMPLE không hợp lệ: '$other' (dùng all | dispatcher | team)")))

    val cliHint =
      if sys.props.getOrElse("os.name", "").toLowerCase.contains("win") then
        "powershell -ExecutionPolicy Bypass -File scripts\\mahilo-connect.ps1 --agent-name <agent>"
      else "scripts/mahilo-connect.sh --agent-name <agent>"

    val signer: EnvelopeSigner = env("MAHILO_SECRET_KEY").fold(EnvelopeSigner.Disabled)(HmacEnvelopeSigner(_))

    for
      startedAt <- Resource.eval(IO.realTime.map(_.toMillis))
      llmClient <- llm
      registry  <- Resource.eval(RemoteTurnRegistry.make)
      ex        <- buildExample(llmClient, registry)
      store     <- Resource.eval(SqliteMessageStore.make(dbPath))
      sessions  <- Resource.eval(SqliteSessionRepository.make(dbPath))
      telemetry <- Resource.eval(InMemoryTelemetry.make)
      gateway   <- Resource.eval(WebSocketHumanGateway.make)
      ports      = MahiloPorts(llmClient, store, sessions, gateway, telemetry, signer)
      mahilo    <- Mahilo.resource(ex.agents, ex.startActive, ports, MahiloConfig())
      _         <- Resource.eval(
                     env("MAHILO_POLICIES").toList.flatMap(_.split(",").map(_.trim)).filter(_.nonEmpty)
                       .foldLeft(IO.unit)((io, p) => io *> mahilo.admin.enablePolicy(p))
                   )
      running    = RunningSetup(example, provider, if scripted then "" else model, safeMode, startedAt)
      settings   = SettingsRoutes(settingsStore, running, restart, env("MAHILO_ADMIN_TOKEN"))
      server    <- HttpServer.resource(mahilo, gateway, "0.0.0.0", port,
                     extraRoutes = RemoteEngineRoutes(registry).routes <+> settings.routes)
      _         <- Resource.eval(IO.println(
                     s"Ví dụ: $example  •  LLM: $provider${if scripted then "" else s" ($model)"}  •  agent: ${ex.agents.map(_.spec.name.value).mkString(", ")}  •  active: ${ex.startActive.map(_.value).mkString(", ")}\n" +
                       s"Giao diện web: http://localhost:$port/ui/  •  HTTP: ${server.baseUri}  •  WebSocket: ws://localhost:$port/ws/<agent>  •  CLI: $cliHint"
                   ))
    yield ()
