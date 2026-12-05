package mahilo.bootstrap

import cats.effect.IO
import io.circe.parser.parse
import munit.CatsEffectSuite
import org.http4s.{Method, Request}
import org.http4s.circe.*
import org.http4s.implicits.*
import mahilo.adapters.local.{Script, ScriptedLlmClient}
import mahilo.application.port.in.ChatOutcome
import mahilo.application.port.out.MessageQuery
import mahilo.bootstrap.TestKit.*
import mahilo.bootstrap.devteam.*
import mahilo.domain.messaging.DeliveryState

/** Bộ agent dev team: Author viết code, 3 reviewer review cho tới khi cả ba approve. */
class DevTeamSpec extends CatsEffectSuite:

  private val reviewerNames = DevTeamTemplates.reviewers.map(_.name.value)
  private val Author        = DevTeamTemplates.author.name

  private val devTeam =
    for
      board <- cats.effect.Resource.eval(ReviewBoard.make(reviewerNames))
      brain  = DevTeamBrain(board)
      sys   <- system(
                 llm = ScriptedLlmClient(brain.reply),
                 agents = DevTeamTemplates.definitions(board),
                 startActive = DevTeamTemplates.startActive,
                 humans = Set(Author)
               )
    yield (sys, board)

  test("vòng review với LLM giả lập: 2 vòng yêu cầu sửa, v3 cả ba approve, tác giả báo người dùng") {
    devTeam.use { (sys, board) =>
      for
        r  <- sys.mahilo.chat.chat(Author, DevTeamScript.request)
        d  <- eventually(sys.human.delivered)(_.nonEmpty, timeout = scala.concurrent.duration.DurationInt(15).seconds)
        st <- board.get
        ms <- eventually(sys.store.query(MessageQuery(limit = 100)))(m => m.size == 18 && m.forall(_.state == DeliveryState.Processed))
      yield
        r match
          case ChatOutcome.Replied(t, _) => assert(t.contains("v1"), t)
          case other                     => fail(other.toString)
        assertEquals(st.status, ReviewStatus.Approved)
        assertEquals(st.submissions.map(_.version), Vector(1, 2, 3))
        def verdicts(v: Int) = reviewerNames.map(r => st.submissions(v - 1).reviews(r).verdict)
        import ReviewVerdict.*
        assertEquals(verdicts(1), List(RequestChanges, RequestChanges, RequestChanges))
        assertEquals(verdicts(2), List(RequestChanges, RequestChanges, Approve))
        assertEquals(verdicts(3), List(Approve, Approve, Approve))
        // Lỗi thật được tìm thấy và sửa: SQL ghép chuỗi ở v1, delete() `> 1` ở v2.
        assert(st.submissions(0).code.contains("VALUES ('$name'"))
        assert(st.submissions(0).reviews("SecurityReviewer").comments.contains("SQL injection"))
        assert(st.submissions(1).code.contains("executeUpdate() > 1"))
        assert(st.submissions(2).code.contains("executeUpdate() == 1"))
        assertEquals(d.map(_._1), Vector(Author), d.map(_._2).mkString("\n---\n"))
        assert(d.head._2.contains("APPROVE"), d)
        // Mỗi vòng: Author gửi cho 3 reviewer, 3 reviewer trả lời Author.
        val routes = ms.groupMapReduce(m => m.envelope.sender.value -> m.envelope.recipient.value)(_ => 1)(_ + _)
        reviewerNames.foreach { r =>
          assertEquals(routes(Author.value -> r), 3)
          assertEquals(routes(r -> Author.value), 3)
        }
    }
  }

  test("reviewer chỉ được nhắn Author, Author chỉ được nhắn reviewer") {
    val defs = DevTeamTemplates.definitions(ReviewBoard.make(reviewerNames).unsafeRunSync()(using cats.effect.unsafe.implicits.global))
    val all  = defs.map(_.spec)
    assertEquals(all.head.contactable(all).map(_.name.value), reviewerNames)
    all.tail.foreach(r => assertEquals(r.contactable(all).map(_.name), List(Author)))
  }

  test("bảng review: trạng thái theo từng phiên bản, approve xong thì mở đợt mới") {
    val s0 = ReviewBoardState(List("A", "B"))
    assertEquals(s0.status, ReviewStatus.Idle)
    val s1 = s0.submit("code v1", "first")
    assertEquals((s1.reviewId, s1.status), (1, ReviewStatus.InReview))
    val s2 = s1.review(Review("A", ReviewVerdict.Approve, "ok")).toOption.get
      .review(Review("B", ReviewVerdict.RequestChanges, "fix")).toOption.get
    assertEquals(s2.status, ReviewStatus.ChangesRequested)
    val s3 = s2.submit("code v2", "fixed")
    assertEquals((s3.latest.map(_.version), s3.status), (Some(2), ReviewStatus.InReview))
    val s4 = List("A", "B").foldLeft(s3)((s, r) => s.review(Review(r, ReviewVerdict.Approve, "")).toOption.get)
    assertEquals(s4.status, ReviewStatus.Approved)
    val s5 = s4.submit("other feature", "new")
    assertEquals((s5.reviewId, s5.submissions.map(_.version)), (2, Vector(1)))
    assert(s1.review(Review("Z", ReviewVerdict.Approve, "")).isLeft)
    assert(s0.review(Review("A", ReviewVerdict.Approve, "")).isLeft)
  }

  test("review_status nói rõ bước tiếp theo cho LLM thật") {
    val st = ReviewBoardState(List("A", "B")).submit("c", "x").review(Review("A", ReviewVerdict.RequestChanges, "1. bug")).toOption.get
    val report = DevTeamTemplates.statusReport(st)
    assert(report.contains("A: REQUEST_CHANGES"), report)
    assert(report.contains("B: (not reviewed yet)"), report)
    assert(report.contains("Still waiting for: B"), report)
  }

  test("post_review từ chối verdict lạ") {
    for
      board <- ReviewBoard.make(reviewerNames)
      tools  = DevTeamTemplates.reviewerTools(board, DevTeamTemplates.bugs)
      post   = tools.find(_.spec.name == "post_review").get
      _     <- board.submit("code", "v1")
      bad   <- post.run(Map("verdict" -> "maybe", "comments" -> ""))
      ok    <- post.run(Map("verdict" -> "approved", "comments" -> "LGTM"))
      st    <- board.get
    yield
      assert(bad.startsWith("Error"), bad)
      assert(ok.contains("APPROVE"), ok)
      assertEquals(st.latest.get.reviews("BugReviewer").verdict, ReviewVerdict.Approve)
  }

  test("API /api/devteam/review trả phiên bản, review và nhãn LLM của từng người") {
    for
      board <- ReviewBoard.make(reviewerNames)
      _     <- board.submit("val x = 1", "first")
      _     <- board.review(Review("DesignReviewer", ReviewVerdict.RequestChanges, "đặt tên lại"))
      routes = DevTeamRoutes(board, Map("DesignReviewer" -> "gemini · gemini-flash-latest")).routes
      resp  <- routes.orNotFound.run(Request[IO](Method.GET, uri"/api/devteam/review"))
      json  <- resp.as[io.circe.Json]
    yield
      val c = json.hcursor
      assertEquals(c.get[String]("status"), Right("in_review"))
      assertEquals(c.downField("versions").downN(0).get[String]("code"), Right("val x = 1"))
      assertEquals(c.downField("versions").downN(0).downField("reviews").downN(0).get[String]("verdict"), Right("REQUEST_CHANGES"))
      assertEquals(c.downField("reviewers").downN(1).get[String]("llm"), Right("gemini · gemini-flash-latest"))
      assertEquals(c.downField("reviewers").downN(0).get[String]("llm"), Right("ChatGPT"))
  }

  test("LlmChoice: provider[:model], chỉ tách ở dấu : đầu tiên") {
    assertEquals(LlmChoice.parse("gemini"), Some(LlmChoice("gemini", None)))
    assertEquals(LlmChoice.parse(" OpenAI:gpt-4o-mini "), Some(LlmChoice("openai", Some("gpt-4o-mini"))))
    assertEquals(LlmChoice.parse("ollama:qwen2.5:3b"), Some(LlmChoice("ollama", Some("qwen2.5:3b"))))
    assertEquals(LlmChoice.parse("  "), None)
  }

  test("Script.call viết JSON hợp lệ cả khi tham số là code nhiều dòng") {
    Script.call("submit_code", "code" -> "s\"a\\b\"\n\tline2").map { reply =>
      val raw = reply.toolCalls.head.rawArguments
      assertEquals(parse(raw).flatMap(_.hcursor.get[String]("code")), Right("s\"a\\b\"\n\tline2"))
    }
  }

  test("mọi comment soạn sẵn trỏ tới dòng có thật trong đúng phiên bản được review") {
    val anchor = """^\[L(\d+)(?:-(\d+))?\]""".r
    for
      v <- 1 to DevTeamScript.LastVersion
      r <- reviewerNames
    do
      val lines = DevTeamScript.code(v).linesIterator.size
      val refs  = DevTeamScript.review(r, v).comments.linesIterator.flatMap(anchor.findFirstMatchIn).toList
      assert(refs.nonEmpty, s"$r v$v không có comment nào gắn dòng")
      refs.foreach { m =>
        val to = Option(m.group(2)).getOrElse(m.group(1)).toInt
        assert(m.group(1).toInt >= 1 && to <= lines, s"$r v$v: ${m.matched} ngoài $lines dòng")
      }
    // Các dòng bị chỉ ra là lỗi thật trong code của phiên bản đó.
    assert(DevTeamScript.code(1).linesIterator.toVector(9).contains("VALUES ('$name'"))   // [L10] SQL injection
    assert(DevTeamScript.code(1).linesIterator.toVector(24).contains("sortBy(_.gpa)"))    // [L25] sắp tăng dần
    assert(DevTeamScript.code(2).linesIterator.toVector(31).contains("executeUpdate() > 1")) // [L32] delete luôn false
  }

  test("get_code đánh số dòng để reviewer ghi [Lx]") {
    for
      board <- ReviewBoard.make(reviewerNames)
      _     <- board.submit("a\nb", "v1")
      out   <- DevTeamTemplates.reviewerTools(board, DevTeamTemplates.bugs).find(_.spec.name == "get_code").get.run(Map.empty)
    yield assert(out.endsWith("1| a\n2| b"), out)
  }
