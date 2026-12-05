package mahilo.bootstrap

import scala.concurrent.duration.*
import cats.effect.IO
import munit.CatsEffectSuite
import org.http4s.{Method, Request}
import org.http4s.circe.*
import org.http4s.implicits.*
import mahilo.adapters.local.ScriptedLlmClient
import mahilo.adapters.llm.openai.{OpenAiCompatibleLlmClient, OpenAiJson}
import mahilo.application.port.out.{LlmRequest, MessageQuery}
import mahilo.bootstrap.TestKit.*
import mahilo.bootstrap.novelty.*
import mahilo.bootstrap.research.{SignOff, SignOffVerdict}
import mahilo.domain.conversation.ChatMessage
import mahilo.domain.messaging.DeliveryState

/** Hội đồng thẩm định tính mới: 13 agent, nhiều vòng phản biện, hồ sơ bằng chứng. */
class NoveltySpec extends CatsEffectSuite:

  private val Chair     = NoveltyCouncil.chair.name
  private val panelists = NoveltyCouncil.panelists.map(_.name.value)
  private val critics   = NoveltyCouncil.critics.map(_.name.value)
  private val small     = NoveltyRoster(List("P", "Q"), List("R2", "PA"), "W", rounds = 2, maxVersions = 2)

  test("hội đồng có hơn 10 agent: Chair, 9 chuyên gia, 2 phản biện, Writer; chỉ Chair nói với mọi người") {
    assertEquals(NoveltyCouncil.members.size, 13)
    val defs = NoveltyCouncil.definitions(NoveltyBoard.make(NoveltyCouncil.roster()).unsafeRunSync()(using cats.effect.unsafe.implicits.global))
    val all  = defs.map(_.spec)
    assertEquals(all.head.contactable(all).size, 12)
    all.tail.foreach(m => assertEquals(m.contactable(all).map(_.name), List(Chair)))
    assert(NoveltyCouncil.criticPrompt(NoveltyCouncil.reviewerTwo).contains("AGAINST novelty"))
  }

  test("trọn một cuộc thẩm định với LLM giả lập: 2 vòng phản biện, mỗi giai đoạn chỉ người nộp cuối báo Chair") {
    val run =
      for
        board <- cats.effect.Resource.eval(NoveltyBoard.make(NoveltyCouncil.roster(rounds = 2)))
        sys   <- system(
                   llm = ScriptedLlmClient(NoveltyBrain(board).reply),
                   agents = NoveltyCouncil.definitions(board),
                   startActive = NoveltyCouncil.startActive,
                   humans = Set(Chair)
                 )
      yield (sys, board)
    run.use { (sys, board) =>
      for
        _  <- sys.mahilo.chat.chat(Chair, NoveltyCouncil.request)
        d  <- eventually(sys.human.delivered)(_.nonEmpty, timeout = 30.seconds)
        st <- board.get
        ms <- eventually(sys.store.query(MessageQuery(limit = 500)))(m => m.forall(_.state == DeliveryState.Processed), timeout = 10.seconds)
      yield
        assertEquals(st.stage, NoveltyStage.Done)
        assert(st.consensus)
        assertEquals(st.entriesIn(NoveltyStage.Positions, 0).map(_.member).toSet, panelists.toSet)
        for r <- 1 to 2 do
          assertEquals(st.entriesIn(NoveltyStage.Critique, r).map(_.member).toSet, critics.toSet, r)
          assertEquals(st.entriesIn(NoveltyStage.Rebuttal, r).map(_.member).toSet, panelists.toSet, r)
        assertEquals(st.entries.map(_.column).distinct,
          Vector("positions", "critique-1", "rebuttal-1", "critique-2", "rebuttal-2"))
        assertEquals(st.dossiers.size, 1)
        assert(st.entries.forall(_.content.startsWith(NoveltyBrain.Marker)), "nội dung giả lập phải tự nhận là giả lập")
        assertEquals(d.map(_._1), Vector(Chair))
        // 5 giai đoạn tranh luận + viết hồ sơ + ký: Chair được báo đúng 7 lần.
        val toChair = ms.count(_.envelope.recipient == Chair)
        assertEquals(toChair, 7)
        assert(ms.forall(m => m.envelope.sender == Chair || m.envelope.recipient == Chair))
    }
  }

  test("bảng: vòng phản biện, OBJECT quay lại viết hồ sơ, hết số bản thì kết thúc và ghi bất đồng") {
    import NoveltyStage.{Synthesis, Done}
    val s1 = NoveltyState(small).open("Mahilo có mới không?").toOption.get
    assertEquals((s1.phaseId, s1.waitingFor), ("positions", List("P", "Q")))
    assert(s1.contribute("R2", "early").isLeft)
    val s2 = s1.contribute("P", "p").flatMap(_.contribute("Q", "q")).toOption.get
    assertEquals((s2.phaseId, s2.waitingFor), ("critique-1", List("R2", "PA")))
    val s3 = s2.contribute("R2", "c").flatMap(_.contribute("PA", "c")).toOption.get
    assertEquals(s3.phaseId, "rebuttal-1")
    val s4 = s3.contribute("P", "r").flatMap(_.contribute("Q", "r")).toOption.get
    assertEquals(s4.phaseId, "critique-2")
    val s5 = s4.contribute("R2", "c2").flatMap(_.contribute("PA", "c2")).flatMap(_.contribute("P", "r2")).flatMap(_.contribute("Q", "r2")).toOption.get
    assertEquals((s5.stage, s5.waitingFor), (Synthesis, List("W")))
    def sign(s: NoveltyState, objector: Option[String]) =
      small.signers.foldLeft(s)((st, m) =>
        st.signOff(SignOff(m, if objector.contains(m) then SignOffVerdict.Objection else SignOffVerdict.Approve, "x")).toOption.get)
    val s6 = sign(s5.submitDossier("W", "v1", "").toOption.get, Some("R2"))
    assertEquals((s6.stage, s6.latest.map(_.version)), (Synthesis, Some(1)))
    val s7 = sign(s6.submitDossier("W", "v2", "fix").toOption.get, Some("PA"))
    assertEquals(s7.stage, Done)
    assert(!s7.consensus, "hết 2 bản mà PA vẫn OBJECT: kết thúc nhưng không đồng thuận")
    assert(NoveltyCouncil.statusReport(s7).contains("WITHOUT consensus"))
  }

  test("chỉ người làm bảng chuyển giai đoạn mới được bảo nhắn Chair") {
    for
      board <- NoveltyBoard.make(small)
      _     <- board.open("Q")
      tools  = (n: String) => NoveltyCouncil.memberTools(board, NoveltyCouncil.masResearcher.copy(name = mahilo.domain.AgentName(n)))
      post   = (n: String) => tools(n).find(_.spec.name == "post_contribution").get.run(Map("content" -> s"$n says"))
      first <- post("P")
      last  <- post("Q")
    yield
      assert(first.contains("Do NOT message anyone"), first)
      assert(last.contains("You were the LAST") && last.contains("'critique-1'"), last)
  }

  test("API: bảng dạng chung cho giao diện và biên bản Markdown") {
    for
      board <- NoveltyBoard.make(NoveltyCouncil.roster())
      _     <- board.open("Mahilo có mới không?")
      _     <- board.contribute("MasResearcher", "Electric Elves đã có proxy agent cho từng người.")
      routes = NoveltyRoutes(board, Map("ReviewerTwo" -> "gemini · gemini-flash-latest")).routes
      resp  <- routes.orNotFound.run(Request[IO](Method.GET, uri"/api/research/board"))
      json  <- resp.as[io.circe.Json]
      md    <- routes.orNotFound.run(Request[IO](Method.GET, uri"/api/novelty/transcript.md")).flatMap(_.as[String])
    yield
      val c = json.hcursor
      assertEquals(c.get[String]("phase"), Right("positions"))
      assertEquals(c.downField("columns").as[List[io.circe.Json]].map(_.size), Right(5))
      assertEquals(c.downField("members").as[List[io.circe.Json]].map(_.size), Right(12))
      assertEquals(c.downField("contributions").downN(0).get[String]("phase"), Right("positions"))
      assertEquals(c.get[List[String]]("critics"), Right(critics))
      assert(md.contains("### MasResearcher · Nhà nghiên cứu hệ đa agent") && md.contains("Electric Elves"), md)
      assert(md.contains("| ReviewerTwo | Phản biện Q1 (Reviewer 2) | gemini · gemini-flash-latest |"), md)
  }

  test("gói bằng chứng có mặt và nêu các công trình đe doạ tính mới") {
    List("Electric Elves", "AutoGen", "Virtual Lab", "ChatRCA", "Magentic Marketplace", "A2A", "H-Perplexity").foreach(k =>
      assert(EvidencePack.text.contains(k), k))
  }

  test("adapter OpenAI-compatible: thử lại theo retryDelay của Gemini, giữ thought_signature cho lượt sau") {
    assertEquals(OpenAiCompatibleLlmClient.retryDelay("", """{"retryDelay": "17s"}""", 0), 18.seconds)
    assertEquals(OpenAiCompatibleLlmClient.retryDelay("3", "", 0), 4.seconds)
    assertEquals(OpenAiCompatibleLlmClient.retryDelay("", "", 1), 4.seconds)
    assert(OpenAiCompatibleLlmClient.retryable(429) && OpenAiCompatibleLlmClient.retryable(503) && !OpenAiCompatibleLlmClient.retryable(400))
    val body =
      """{"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"call_sig_1","type":"function",
        |"function":{"name":"read_board","arguments":"{}"},"extra_content":{"google":{"thought_signature":"SIG"}}}]}}]}""".stripMargin
    val reply = OpenAiJson.reply(body).toOption.get
    val next  = OpenAiJson.request(LlmRequest(List(ChatMessage.Assistant(None, reply.toolCalls))), "m", Some(OpenAiJson.GeminiSkipSignature)).noSpaces
    assert(next.contains("\"thought_signature\":\"SIG\""), next)
    val old = ChatMessage.Assistant(None, List(reply.toolCalls.head.copy(id = "forgotten")))
    assert(OpenAiJson.request(LlmRequest(List(old)), "m", Some(OpenAiJson.GeminiSkipSignature)).noSpaces.contains("skip_thought_signature_validator"))
    assert(!OpenAiJson.request(LlmRequest(List(old)), "m").noSpaces.contains("extra_content"))
  }

  test("BoardTurnEngine: mỗi lượt một lời gọi LLM, tự nộp lên bảng, người nộp cuối nhắn Chair qua broker") {
    val calls = java.util.concurrent.atomic.AtomicInteger(0)
    // LLM thành viên chỉ trả văn bản, không gọi tool (như Gemini quên gọi post_contribution).
    val memberLlm = ScriptedLlmClient { req =>
      calls.incrementAndGet()
      val u = req.messages.collect { case ChatMessage.User(c) => c }.last
      assert(req.tools.isEmpty)
      if u.contains("'VERDICT: APPROVE'") then mahilo.adapters.local.Script.say("**VERDICT: APPROVE**\nhồ sơ trung thực")
      else if u.contains("CHANGES:") then
        mahilo.adapters.local.Script.say("CHANGES: first version\n" + NoveltyCouncil.dossierSections.map(x => s"## $x\n...").mkString("\n"))
      else mahilo.adapters.local.Script.say("Ý kiến thật của một thành viên.")
    }
    val run =
      for
        board <- cats.effect.Resource.eval(NoveltyBoard.make(NoveltyCouncil.roster(rounds = 1)))
        brain  = NoveltyBrain(board)
        sys   <- system(
                   llm = ScriptedLlmClient(brain.reply),
                   agents = NoveltyCouncil.definitions(board, m =>
                     Option.when(m != NoveltyCouncil.chair)(BoardTurnEngine(mahilo.application.service.ToolLoopEngine(memberLlm, mahilo.adapters.local.InMemoryTelemetry.make.unsafeRunSync()(using cats.effect.unsafe.implicits.global)), board, m.name.value))),
                   startActive = NoveltyCouncil.startActive,
                   humans = Set(Chair)
                 )
      yield (sys, board)
    run.use { (sys, board) =>
      for
        _  <- sys.mahilo.chat.chat(Chair, NoveltyCouncil.request)
        _  <- eventually(sys.human.delivered)(_.nonEmpty, timeout = 30.seconds)
        st <- board.get
      yield
        assert(st.consensus)
        assertEquals(st.entriesIn(NoveltyStage.Positions, 0).map(_.content).distinct, Vector("Ý kiến thật của một thành viên."))
        assertEquals(st.dossiers.head.changes, "first version")
        assertEquals(st.dossiers.head.signOffs("ReviewerTwo").comments, "hồ sơ trung thực")
        // quan điểm 9 + phản biện 2 + phản hồi 9 + hồ sơ 1 + ký 11 = 32 lượt, mỗi lượt đúng một lời gọi.
        assertEquals(calls.get, 32)
    }
  }

  test("đọc dòng VERDICT và CHANGES dù LLM thêm markdown") {
    assertEquals(NoveltyCouncil.splitVerdict("**VERDICT: OBJECT**\n- thiếu baseline"), Some("OBJECT" -> "- thiếu baseline"))
    assertEquals(NoveltyCouncil.splitVerdict("Tôi nghĩ là ổn"), None)
    assertEquals(NoveltyCouncil.splitChanges("CHANGES: sửa mục 5\n## 1. A"), ("sửa mục 5", "## 1. A"))
  }

