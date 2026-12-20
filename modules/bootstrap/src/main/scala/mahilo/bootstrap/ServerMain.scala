package mahilo.bootstrap

import cats.effect.{Deferred, ExitCode, IO, IOApp, Resource}
import cats.syntax.all.*
import dev.langchain4j.model.chat.ChatModel
import mahilo.adapters.http.{HttpServer, WebSocketHumanGateway}
import scala.concurrent.duration.*
import mahilo.adapters.langchain4j.{ChatModelFromLlmClient, LangChain4jModels, LangGraph4jEngine}
import mahilo.adapters.local.{HmacEnvelopeSigner, InMemoryTelemetry, Script, ScriptedLlmClient}
import mahilo.adapters.persistence.sqlite.{SqliteMessageStore, SqliteSessionRepository}
import mahilo.adapters.remote.{RemoteAgentEngine, RemoteEngineRoutes, RemoteTurnRegistry}
import mahilo.application.{Mahilo, MahiloConfig, MahiloPorts}
import mahilo.application.port.out.{AgentEngine, EnvelopeSigner, LlmClient, Telemetry}
import mahilo.application.service.{AgentDefinition, ToolLoopEngine}
import mahilo.bootstrap.devteam.{DevTeamBrain, DevTeamRoutes, DevTeamTemplates, ReviewBoard}
import mahilo.bootstrap.research.{ResearchBoard, ResearchBrain, ResearchRoutes, ResearchTemplates}
import mahilo.bootstrap.novelty.{BoardTurnEngine, NoveltyBoard, NoveltyBrain, NoveltyCouncil, NoveltyRoutes}
import mahilo.bootstrap.settings.{RunningSetup, SettingsRoutes, SettingsStore}
import mahilo.bootstrap.templates.{CentralizedTemplates, TeamOfAgentsTemplates}
import mahilo.domain.AgentName

/** COMPOSITION ROOT cho server thật. Python: `run_server.py` của từng ví dụ, `control_plane.py`.
  *
  * Đây là nơi DUY NHẤT biết hết các adapter. Đổi công nghệ = sửa vài dòng ở đây, lõi
  * không đổi. Cấu hình bằng biến môi trường:
  *
  *   MAHILO_EXAMPLE      all (mặc định: mọi agent mẫu) | dispatcher | team | devteam | research | novelty — chọn bộ agent
  *                       (xem docs/user-guide.md và docs/scenarios.md)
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
  *   MAHILO_OLLAMA_BASE_URL, MAHILO_GEMINI_BASE_URL, MAHILO_OPENAI_BASE_URL
  *                       URL riêng từng nhà cung cấp, cho agent dùng nhà cung cấp khác MAHILO_LLM (vd Ollama trên Azure)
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
  *   MAHILO_DEVTEAM_AUTHOR_LLM, MAHILO_DEVTEAM_BUGS_LLM, MAHILO_DEVTEAM_DESIGN_LLM, MAHILO_DEVTEAM_SECURITY_LLM
  *                            LLM riêng cho từng thành viên dev team, dạng provider[:model]
  *                            (vd anthropic, openai:gpt-4o-mini, gemini, ollama:qwen2.5:3b). Bỏ trống = MAHILO_LLM.
  *   MAHILO_DEVTEAM_FAKE_DELAY_MS  với LLM giả lập: mỗi lượt dev team "suy nghĩ" bấy lâu (mặc định 1200)
  *
  *   MAHILO_RESEARCH_{PI,PHYSICIST,CHEMIST,ASTRONOMER,CS,SKEPTIC,ENGINEER}_LLM
  *                            LLM riêng cho từng thành viên hội đồng nghiên cứu, dạng provider[:model]. Bỏ trống = MAHILO_LLM.
  *   MAHILO_RESEARCH_FAKE_DELAY_MS với LLM giả lập: mỗi lượt hội đồng "suy nghĩ" bấy lâu (mặc định 1200)
  *
  *   MAHILO_NOVELTY_<GHẾ>_LLM  LLM riêng cho từng ghế hội đồng thẩm định tính mới (CHAIR, MAS, HITL, CSCW, ARCH, PROTO,
  *                            SCOUT, EVAL, PRACT, ETHICS, R2, PRIOR, WRITER), dạng provider[:model]. Bỏ trống = MAHILO_LLM.
  *   MAHILO_NOVELTY_ROUNDS    số vòng phản biện ↔ phản hồi (mặc định 2)
  *   MAHILO_NOVELTY_MAX_VERSIONS số bản hồ sơ tối đa trước khi kết thúc và ghi nhận bất đồng (mặc định 3)
  *   MAHILO_NOVELTY_EVIDENCE  file gói bằng chứng thay cho bản đóng gói (resources/novelty/evidence-pack.md)
  *   MAHILO_LLM_MIN_INTERVAL_MS khoảng cách tối thiểu giữa hai lời gọi LLM (giữ dưới giới hạn RPM của gói miễn phí)
  *   MAHILO_DELIVERY_WORKERS  số agent được xử lý tin cùng lúc (mặc định 1: lần lượt từng agent như Mahilo Python)
  *   MAHILO_LLM_FALLBACK_MODELS model dự phòng (cùng nhà cung cấp, cách nhau dấu phẩy) khi model chính quá tải / hết quota
  *   MAHILO_GEMINI_FALLBACK_MODELS (và MAHILO_<TÊN>_FALLBACK_MODELS) model dự phòng chỉ cho một nhà cung cấp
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
    val scripted = LlmClients.isFake(provider)
    val preset   = LlmClients.preset(provider)
    val model    = env("MAHILO_LLM_MODEL").getOrElse(LlmClients.defaultModel(provider))
    val baseUrl  = preset.map(_.url(env))

    def requireKey: IO[String] = LlmClients.apiKey(provider, env)

    // ---- Port LlmClient ----
    // Bộ não giả lập: dev team và hội đồng nghiên cứu có kịch bản riêng (cần bảng của mình), các agent khác dùng DemoBrain.
    def fakeLlm(devTeam: DevTeamBrain, research: ResearchBrain, novelty: NoveltyBrain): LlmClient =
      ScriptedLlmClient { req =>
        val agent = Script.agentName(req)
        if devTeam.handles(agent) then devTeam.reply(req)
        else if research.handles(agent) then research.reply(req)
        else if example == "novelty" && novelty.handles(agent) then novelty.reply(req)
        else DemoBrain.reply(req)
      }

    def llm(fake: LlmClient): Resource[IO, LlmClient] =
      if scripted then Resource.pure(fake) else LlmClients.resource(provider, model, baseUrl, env)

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

    // ---- LLM riêng cho một thành viên (dev team, hội đồng nghiên cứu): biến `llmVar` = provider[:model] ----
    // @return engine riêng (None = dùng LLM chung) và nhãn hiện trên tab
    def memberLlm(llmVar: String, persona: String, fake: LlmClient, telemetry: Telemetry): Resource[IO, (Option[AgentEngine], String)] =
      env(llmVar).flatMap(LlmChoice.parse) match
        case None =>
          Resource.pure((None, if scripted then s"giả lập · $persona" else s"$provider · $model"))
        case Some(c) if LlmClients.isFake(c.provider) =>
          Resource.pure((Some(ToolLoopEngine(fake, telemetry)), s"giả lập · $persona"))
        case Some(c) =>
          val m2 = c.model.getOrElse(LlmClients.defaultModel(c.provider))
          // MAHILO_LLM_BASE_URL chỉ áp cho đúng nhà cung cấp của MAHILO_LLM; nhà cung cấp khác dùng MAHILO_<TÊN>_BASE_URL.
          val url = if c.provider == provider then baseUrl else LlmClients.preset(c.provider).flatMap(_.ownUrl(env))
          LlmClients.resource(c.provider, m2, url, env).map(cl => (Some(ToolLoopEngine(cl, telemetry)), s"${c.provider} · $m2"))

    // ---- Dev team: tác giả + 3 reviewer, mỗi người có thể dùng một LLM riêng ----
    def devTeamExample(board: ReviewBoard, fake: LlmClient, telemetry: Telemetry): Resource[IO, Example] =
      DevTeamTemplates.members.traverse(m => memberLlm(m.llmVar, s"vai ${m.persona}", fake, telemetry).map(m -> _)).map { chosen =>
        val byMember = chosen.toMap
        val labels   = chosen.map((m, el) => m.name.value -> el._2).toMap
        Example(
          DevTeamTemplates.definitions(board, m => byMember(m)._1, m => byMember(m)._2),
          DevTeamTemplates.startActive,
          DevTeamRoutes(board, labels).routes
        )
      }

    // ---- Hội đồng nghiên cứu: PI + 4 ngành + phản biện + kỹ sư, mỗi người có thể dùng một LLM riêng ----
    def researchExample(board: ResearchBoard, fake: LlmClient, telemetry: Telemetry): Resource[IO, Example] =
      ResearchTemplates.members.traverse(m => memberLlm(m.llmVar, m.persona, fake, telemetry).map(m -> _)).map { chosen =>
        val byMember = chosen.toMap
        val labels   = chosen.map((m, el) => m.name.value -> el._2).toMap
        Example(
          ResearchTemplates.definitions(board, m => byMember(m)._1, m => byMember(m)._2),
          ResearchTemplates.startActive,
          ResearchRoutes(board, labels).routes
        )
      }

    // ---- Hội đồng thẩm định tính mới: Chair + 9 chuyên gia + 2 phản biện + Writer ----
    // Với LLM thật, mỗi thành viên (trừ Chair) chạy qua BoardTurnEngine: một lời gọi LLM mỗi lượt, tự nộp lên bảng.
    def noveltyExample(board: NoveltyBoard, llm: LlmClient, fake: LlmClient, telemetry: Telemetry): Resource[IO, Example] =
      NoveltyCouncil.members.traverse(m => memberLlm(m.llmVar, m.persona, fake, telemetry).map(m -> _)).map { chosen =>
        val byMember = chosen.toMap
        val labels   = chosen.map((m, el) => m.name.value -> el._2).toMap
        def engine(m: mahilo.bootstrap.research.ResearchMember): Option[AgentEngine] =
          val own = byMember(m)._1
          if scripted || m == NoveltyCouncil.chair then own
          else Some(BoardTurnEngine(own.getOrElse(ToolLoopEngine(llm, telemetry)), board, m.name.value))
        Example(
          NoveltyCouncil.definitions(board, engine, m => byMember(m)._2),
          NoveltyCouncil.startActive,
          NoveltyRoutes(board, labels).routes
        )
      }

    def buildExample(llm: LlmClient, registry: RemoteTurnRegistry, board: ReviewBoard, researchBoard: ResearchBoard, noveltyBoard: NoveltyBoard, fake: LlmClient, telemetry: Telemetry): Resource[IO, Example] = example match
      case "team"       => teamExample(llm, registry)
      case "dispatcher" => dispatcherExample(llm, registry)
      case "devteam"    => devTeamExample(board, fake, telemetry)
      case "research"   => researchExample(researchBoard, fake, telemetry)
      // Không nằm trong "all": cùng API bảng với hội đồng nghiên cứu, và nên chạy với LLM thật.
      case "novelty"    => noveltyExample(noveltyBoard, llm, fake, telemetry)
      // Mọi bộ cùng lúc: tiện để thử trên giao diện web (mỗi agent một tab).
      case "all" =>
        for
          d  <- dispatcherExample(llm, registry)
          t  <- teamExample(llm, registry)
          dt <- devTeamExample(board, fake, telemetry)
          rs <- researchExample(researchBoard, fake, telemetry)
        yield Example(
          d.agents ++ t.agents ++ dt.agents ++ rs.agents,
          d.startActive ++ t.startActive ++ dt.startActive ++ rs.startActive,
          dt.routes <+> rs.routes
        )
      case other =>
        Resource.eval(IO.raiseError(IllegalArgumentException(s"MAHILO_EXAMPLE không hợp lệ: '$other' (dùng all | dispatcher | team | devteam | research | novelty)")))

    val cliHint =
      if sys.props.getOrElse("os.name", "").toLowerCase.contains("win") then
        "powershell -ExecutionPolicy Bypass -File scripts\\mahilo-connect.ps1 --agent-name <agent>"
      else "scripts/mahilo-connect.sh --agent-name <agent>"

    val signer: EnvelopeSigner = env("MAHILO_SECRET_KEY").fold(EnvelopeSigner.Disabled)(HmacEnvelopeSigner(_))

    for
      startedAt <- Resource.eval(IO.realTime.map(_.toMillis))
      board     <- Resource.eval(ReviewBoard.make(DevTeamTemplates.reviewers.map(_.name.value)))
      rBoard    <- Resource.eval(ResearchBoard.make(ResearchTemplates.roster))
      nBoard    <- Resource.eval(NoveltyBoard.make(NoveltyCouncil.roster(
                     env("MAHILO_NOVELTY_ROUNDS").flatMap(_.toIntOption).getOrElse(2).max(1),
                     env("MAHILO_NOVELTY_MAX_VERSIONS").flatMap(_.toIntOption).getOrElse(3).max(1)
                   )))
      fake       = fakeLlm(
                     DevTeamBrain(board, env("MAHILO_DEVTEAM_FAKE_DELAY_MS").flatMap(_.toLongOption).getOrElse(1200L).millis),
                     ResearchBrain(rBoard, env("MAHILO_RESEARCH_FAKE_DELAY_MS").flatMap(_.toLongOption).getOrElse(1200L).millis),
                     NoveltyBrain(nBoard, env("MAHILO_RESEARCH_FAKE_DELAY_MS").flatMap(_.toLongOption).getOrElse(1200L).millis)
                   )
      llmClient <- llm(fake)
      telemetry <- Resource.eval(InMemoryTelemetry.make)
      registry  <- Resource.eval(RemoteTurnRegistry.make)
      ex        <- buildExample(llmClient, registry, board, rBoard, nBoard, fake, telemetry)
      store     <- Resource.eval(SqliteMessageStore.make(dbPath))
      sessions  <- Resource.eval(SqliteSessionRepository.make(dbPath))
      gateway   <- Resource.eval(WebSocketHumanGateway.make)
      ports      = MahiloPorts(llmClient, store, sessions, gateway, telemetry, signer)
      mahilo    <- Mahilo.resource(ex.agents, ex.startActive, ports,
                     MahiloConfig(deliveryWorkers = env("MAHILO_DELIVERY_WORKERS").flatMap(_.toIntOption).getOrElse(1)))
      _         <- Resource.eval(
                     env("MAHILO_POLICIES").toList.flatMap(_.split(",").map(_.trim)).filter(_.nonEmpty)
                       .foldLeft(IO.unit)((io, p) => io *> mahilo.admin.enablePolicy(p))
                   )
      running    = RunningSetup(example, provider, if scripted then "" else model, safeMode, startedAt)
      settings   = SettingsRoutes(settingsStore, running, restart, env("MAHILO_ADMIN_TOKEN"))
      server    <- HttpServer.resource(mahilo, gateway, "0.0.0.0", port,
                     extraRoutes = RemoteEngineRoutes(registry).routes <+> settings.routes <+> ex.routes)
      _         <- Resource.eval(IO.println(
                     s"Ví dụ: $example  •  LLM: $provider${if scripted then "" else s" ($model)"}  •  agent: ${ex.agents.map(_.spec.name.value).mkString(", ")}  •  active: ${ex.startActive.map(_.value).mkString(", ")}\n" +
                       s"Giao diện web: http://localhost:$port/ui/  •  HTTP: ${server.baseUri}  •  WebSocket: ws://localhost:$port/ws/<agent>  •  CLI: $cliHint"
                   ))
    yield ()
