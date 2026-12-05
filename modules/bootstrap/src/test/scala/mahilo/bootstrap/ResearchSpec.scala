package mahilo.bootstrap

import scala.concurrent.duration.*
import cats.effect.IO
import munit.CatsEffectSuite
import org.http4s.{Method, Request}
import org.http4s.circe.*
import org.http4s.implicits.*
import mahilo.adapters.local.ScriptedLlmClient
import mahilo.application.port.in.ChatOutcome
import mahilo.application.port.out.MessageQuery
import mahilo.bootstrap.TestKit.*
import mahilo.bootstrap.research.*
import mahilo.domain.messaging.DeliveryState

/** Hội đồng nghiên cứu liên ngành: PI + 4 ngành + phản biện + kỹ sư, từ lý thuyết đến hồ sơ sản phẩm. */
class ResearchSpec extends CatsEffectSuite:

  private val PI          = ResearchTemplates.pi.name
  private val disciplines = ResearchTemplates.disciplines.map(_.name.value)
  private val skeptic     = ResearchTemplates.skeptic.name.value
  private val engineer    = ResearchTemplates.engineer.name.value
  private val roster      = ResearchRoster(List("P", "C"), "S", "E")

  private val council =
    for
      board <- cats.effect.Resource.eval(ResearchBoard.make(ResearchTemplates.roster))
      sys   <- system(
                 llm = ScriptedLlmClient(ResearchBrain(board).reply),
                 agents = ResearchTemplates.definitions(board),
                 startActive = ResearchTemplates.startActive,
                 humans = Set(PI)
               )
    yield (sys, board)

  test("trọn một đề tài với LLM giả lập: tranh luận 3 vòng, v1 bị 2 OBJECT, v2 cả hội đồng APPROVE, PI báo người dùng") {
    council.use { (sys, board) =>
      for
        r  <- sys.mahilo.chat.chat(PI, ResearchScript.request)
        d  <- eventually(sys.human.delivered)(_.nonEmpty, timeout = 20.seconds)
        st <- board.get
        ms <- eventually(sys.store.query(MessageQuery(limit = 200)))(m => m.size == 42 && m.forall(_.state == DeliveryState.Processed))
      yield
        r match
          case ChatOutcome.Replied(t, _) => assert(t.contains("mở đề tài"), t)
          case other                     => fail(other.toString)
        assertEquals(st.phase, ResearchPhase.Done)
        assertEquals(st.topicId, 1)
        // Mỗi ngành nộp quan điểm và phản hồi, Skeptic phản biện một lần, đúng thứ tự giai đoạn.
        assertEquals(st.contributionsIn(ResearchPhase.Positions).map(_.member).toSet, disciplines.toSet)
        assertEquals(st.contributionsIn(ResearchPhase.Critique).map(_.member), Vector(skeptic))
        assertEquals(st.contributionsIn(ResearchPhase.Rebuttal).map(_.member).toSet, disciplines.toSet)
        assertEquals(st.contributions.map(_.phase).distinct, Vector(ResearchPhase.Positions, ResearchPhase.Critique, ResearchPhase.Rebuttal))
        // Hồ sơ: v1 bị Chemist và Skeptic phản đối, v2 sửa đúng hai điểm đó và được duyệt.
        assertEquals(st.artifacts.map(_.version), Vector(1, 2))
        val objections = st.artifacts(0).signOffs.values.filter(_.verdict == SignOffVerdict.Objection).map(_.member).toSet
        assertEquals(objections, Set("Chemist", skeptic))
        assert(st.artifacts(1).signOffs.values.forall(_.verdict == SignOffVerdict.Approve))
        assertEquals(st.artifacts(1).signOffs.size, 5)
        assert(!st.artifacts(0).content.contains("UV-Vis-NIR") && st.artifacts(1).content.contains("UV-Vis-NIR"))
        assert(st.artifacts(1).content.contains("≥ 15°C"))
        ResearchTemplates.artifactSections.indices.foreach(i => assert(st.artifacts(1).content.contains(s"## ${i + 1}. "), i))
        assertEquals(d.map(_._1), Vector(PI), d.map(_._2).mkString("\n---\n"))
        assert(d.head._2.contains("v2"), d)
        // Tin chỉ đi giữa PI và hội đồng; mỗi thành viên trả lời PI đúng số lần được nhờ.
        val routes = ms.groupMapReduce(m => m.envelope.sender.value -> m.envelope.recipient.value)(_ => 1)(_ + _)
        assert(routes.keys.forall((s, r) => s == PI.value || r == PI.value), routes)
        disciplines.foreach(m => assertEquals((routes(PI.value -> m), routes(m -> PI.value)), (4, 4), m))
        assertEquals((routes(PI.value -> skeptic), routes(skeptic -> PI.value)), (3, 3))
        assertEquals((routes(PI.value -> engineer), routes(engineer -> PI.value)), (2, 2))
    }
  }

  test("chuyên gia chỉ được nhắn PI, PI nhắn được cả hội đồng") {
    val defs = ResearchTemplates.definitions(ResearchBoard.make(ResearchTemplates.roster).unsafeRunSync()(using cats.effect.unsafe.implicits.global))
    val all  = defs.map(_.spec)
    assertEquals(all.head.contactable(all).map(_.name.value).toSet, ResearchTemplates.council.map(_.name.value).toSet)
    all.tail.foreach(m => assertEquals(m.contactable(all).map(_.name), List(PI)))
  }

  test("bảng nghiên cứu tự chuyển giai đoạn khi đủ người nộp, OBJECT quay về tổng hợp") {
    import ResearchPhase.{Positions, Critique, Rebuttal, Synthesis, Done}
    val s0 = ResearchBoardState(roster)
    assert(s0.contribute("P", "x").isLeft)
    val s1 = s0.open("Q?", "kit").toOption.get
    assertEquals((s1.phase, s1.waitingFor), (Positions, List("P", "C")))
    assert(s1.open("again", "") .isLeft, "không mở đề tài mới khi đề tài cũ chưa xong")
    assert(s1.contribute("S", "too early").isLeft, "Skeptic không nộp ở giai đoạn quan điểm")
    val s2 = s1.contribute("P", "p").flatMap(_.contribute("C", "c")).toOption.get
    assertEquals((s2.phase, s2.waitingFor), (Critique, List("S")))
    val s3 = s2.contribute("S", "crit").toOption.get
    assertEquals(s3.phase, Rebuttal)
    val s4 = s3.contribute("P", "r").flatMap(_.contribute("C", "r")).toOption.get
    assertEquals((s4.phase, s4.waitingFor), (Synthesis, List("E")))
    assert(s4.submitArtifact("P", "a", "").isLeft, "chỉ kỹ sư nộp hồ sơ")
    val s5 = s4.submitArtifact("E", "artifact", "v1").toOption.get
    assertEquals((s5.phase, s5.waitingFor), (ResearchPhase.SignOff, List("P", "C", "S")))
    assert(s5.signOff(SignOff("E", SignOffVerdict.Approve, "")).isLeft, "kỹ sư không tự ký")
    val s6 = List("P", "C").foldLeft(s5)((s, m) => s.signOff(SignOff(m, SignOffVerdict.Approve, "")).toOption.get)
      .signOff(SignOff("S", SignOffVerdict.Objection, "no control")).toOption.get
    assertEquals((s6.phase, s6.latest.map(_.version)), (Synthesis, Some(1)))
    val s7 = s6.submitArtifact("E", "artifact 2", "control added").toOption.get
    val s8 = List("P", "C", "S").foldLeft(s7)((s, m) => s.signOff(SignOff(m, SignOffVerdict.Approve, "ok")).toOption.get)
    assertEquals((s8.phase, s8.artifacts.size), (Done, 2))
    val s9 = s8.open("next", "plan").toOption.get
    assertEquals((s9.topicId, s9.phase, s9.contributions, s9.artifacts), (2, Positions, Vector.empty, Vector.empty))
  }

  test("board_status và read_board nói rõ bước tiếp theo cho LLM thật") {
    val st = ResearchBoardState(roster).open("Q?", "kit").flatMap(_.contribute("P", "pos")).toOption.get
    val status = ResearchTemplates.statusReport(st)
    assert(status.contains("phase 'positions'") && status.contains("done: P"), status)
    assert(status.contains("NEXT: Ask C to post their independent position"), status)
    assert(ResearchTemplates.taskFor(st, "C").startsWith("post your independent position"))
    assert(ResearchTemplates.taskFor(st, "P").startsWith("Nothing for you"))
    assert(ResearchTemplates.render(st).contains("### P\npos"))
    assert(ResearchTemplates.statusReport(ResearchBoardState(roster)).contains("call open_topic"))
  }

  test("sign_off từ chối verdict lạ, chấp nhận cách viết hay gặp") {
    for
      board <- ResearchBoard.make(roster)
      _     <- board.open("Q", "kit")
      _     <- board.contribute("P", "p") *> board.contribute("C", "c") *> board.contribute("S", "s")
      _     <- board.contribute("P", "r") *> board.contribute("C", "r")
      _     <- board.submitArtifact("E", "a", "v1")
      tools  = ResearchTemplates.expertTools(board, ResearchTemplates.physicist.copy(name = mahilo.domain.AgentName("P")))
      sign   = tools.find(_.spec.name == "sign_off").get
      bad   <- sign.run(Map("verdict" -> "maybe", "comments" -> ""))
      ok    <- sign.run(Map("verdict" -> "approved", "comments" -> "ok"))
      st    <- board.get
    yield
      assert(bad.startsWith("Error"), bad)
      assert(ok.contains("APPROVE on artifact v1"), ok)
      assertEquals(st.latest.get.signOffs("P").verdict, SignOffVerdict.Approve)
      assertEquals(SignOffVerdict.parse("request changes"), Some(SignOffVerdict.Objection))
  }

  test("API /api/research/board trả đề tài, ý kiến, hồ sơ, chữ ký và nhãn LLM") {
    for
      board <- ResearchBoard.make(ResearchTemplates.roster)
      _     <- board.open(ResearchScript.question, ResearchScript.deliverable)
      _     <- board.contribute("Physicist", "P_net = ...")
      routes = ResearchRoutes(board, Map("Chemist" -> "gemini · gemini-flash-latest")).routes
      resp  <- routes.orNotFound.run(Request[IO](Method.GET, uri"/api/research/board"))
      json  <- resp.as[io.circe.Json]
    yield
      val c = json.hcursor
      assertEquals(c.get[String]("phase"), Right("positions"))
      assertEquals(c.get[List[String]]("waiting_for"), Right(List("Chemist", "Astronomer", "ComputerScientist")))
      assertEquals(c.downField("contributions").downN(0).get[String]("member"), Right("Physicist"))
      assertEquals(c.downField("disciplines").downN(1).get[String]("llm"), Right("gemini · gemini-flash-latest"))
      assertEquals(c.downField("disciplines").downN(0).get[String]("llm"), Right("vai nhà vật lý"))
      assertEquals(c.downField("phases").downN(5).get[String]("id"), Right("done"))
  }

  test("nội dung soạn sẵn đủ cho mọi thành viên và mọi giai đoạn") {
    disciplines.foreach { m =>
      assert(!ResearchScript.position(m).contains("chưa có"), m)
      assert(!ResearchScript.rebuttal(m).contains("không có"), m)
    }
    // Phản biện nhắc tới từng ngành, để mỗi người có điều phải trả lời.
    disciplines.foreach(m => assert(ResearchScript.critique.contains(s"$m:"), m))
    assertEquals(ResearchTemplates.artifactSections.size, 8)
  }
