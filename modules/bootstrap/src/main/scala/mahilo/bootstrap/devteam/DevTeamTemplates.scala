package mahilo.bootstrap.devteam

import cats.effect.IO
import mahilo.application.port.out.AgentEngine
import mahilo.application.service.{AgentDefinition, CustomTool}
import mahilo.domain.AgentName
import mahilo.domain.agent.{AgentRole, AgentSpec, ContactRule}
import mahilo.domain.tool.{ToolParam, ToolSpec}

/** Bộ agent "dev team": một tác giả viết code, ba đồng đội review cho tới khi cả ba approve.
  *
  * Bài toán thật: mỗi người trong team code cùng một AI khác nhau (Claude, ChatGPT, Gemini).
  * Thay vì đẩy PR lên, chờ comment, tải JSON review về cho AI đọc rồi lại push, ở đây tác giả
  * và các reviewer là agent nói chuyện trực tiếp qua Mahilo:
  *
  * {{{
  *   người dùng ─► Author ─submit_code─► [ReviewBoard v1]
  *                 Author ─chat_with_agent─► BugReviewer, DesignReviewer, SecurityReviewer
  *   mỗi reviewer ─get_code─► đọc v1 ─post_review─► APPROVE / REQUEST_CHANGES ─chat_with_agent─► Author
  *   Author ─review_status─► còn chờ ai? ai yêu cầu sửa?
  *          ├─ có yêu cầu sửa ─► sửa ─submit_code v2─► hỏi lại cả ba ... (lặp)
  *          └─ cả ba approve  ─► contact_human: "xong, sẵn sàng merge"
  * }}}
  *
  * Mỗi thành viên có thể dùng một LLM riêng (xem `DevTeamMember.llmVar`).
  */
object DevTeamTemplates:

  val author: DevTeamMember = DevTeamMember(
    AgentName("Author"), "Tác giả", "viết code và sửa theo review", "Claude", "MAHILO_DEVTEAM_AUTHOR_LLM"
  )

  val bugs: DevTeamMember = DevTeamMember(
    AgentName("BugReviewer"), "Reviewer: bug & tính đúng",
    "correctness: logic bugs, wrong ordering, edge cases (empty input, NaN, off-by-one), resource leaks, wrong return values",
    "ChatGPT", "MAHILO_DEVTEAM_BUGS_LLM"
  )

  val design: DevTeamMember = DevTeamMember(
    AgentName("DesignReviewer"), "Reviewer: clean code & thiết kế",
    "clean code and design: naming, single responsibility, immutability, duplication, error handling style, one type per file",
    "Gemini", "MAHILO_DEVTEAM_DESIGN_LLM"
  )

  val security: DevTeamMember = DevTeamMember(
    AgentName("SecurityReviewer"), "Reviewer: bảo mật & test",
    "security and tests: SQL injection, input validation, unsafe string building, and whether tests cover the risky paths",
    "Claude", "MAHILO_DEVTEAM_SECURITY_LLM"
  )

  val reviewers: List[DevTeamMember] = List(bugs, design, security)
  val members: List[DevTeamMember]   = author :: reviewers

  // ---------------- Prompt ----------------

  val authorPrompt: String =
    s"""You are the author in a small dev team. Your teammates ${reviewers.map(_.name.value).mkString(", ")} review every change you make.
       |When your user asks for a feature, write the code, call submit_code with the FULL code and a short summary,
       |then use chat_with_agent once for EACH reviewer to ask them to review that version (they read it with get_code).
       |When a reviewer messages you, call review_status. If it says you are still waiting, do nothing else.
       |If every reviewer has reviewed and someone requested changes, fix EVERY comment, call submit_code again with the
       |full new code, and ask all reviewers to review the new version.
       |When everyone approves, use contact_human to tell your user the code is ready, listing what was fixed.
       |Never argue with a review you agree with; if you disagree, explain why in your message to that reviewer.""".stripMargin

  def reviewerPrompt(m: DevTeamMember): String =
    s"""You are a code reviewer in a small dev team. Your focus: ${m.focus}.
       |When ${author.name.value} asks you to review, call get_code, review ONLY within your focus, then call post_review with
       |verdict APPROVE or REQUEST_CHANGES and concrete comments (what is wrong, why, how to fix), one per line.
       |get_code shows line numbers: start each comment with the line it is about, like "[L12] ..." or "[L12-14] ...",
       |so the comment is shown next to that code.
       |Request changes only for real problems; small optional nits go into an APPROVE.
       |After post_review, use chat_with_agent to send ${author.name.value} your verdict and comments.
       |Re-check that your earlier comments were really fixed and that the fix did not break something else.""".stripMargin

  // ---------------- Tool ----------------

  def authorTools(board: ReviewBoard): List[CustomTool] = List(
    CustomTool(
      ToolSpec("submit_code", "Submit a new version of the code for review (like pushing to a pull request)",
        List(ToolParam("code", "the FULL code of this version"), ToolParam("changes", "what changed since the previous version"))),
      args =>
        board.submit(args.getOrElse("code", ""), args.getOrElse("changes", "")).map { s =>
          s"Submitted version ${s.version}. Now ask each reviewer (${reviewers.map(_.name.value).mkString(", ")}) " +
            s"to review version ${s.version} with chat_with_agent."
        }
    ),
    CustomTool(
      ToolSpec("review_status", "See which reviewers approved or requested changes on the latest version", Nil),
      _ => board.get.map(statusReport)
    )
  )

  def reviewerTools(board: ReviewBoard, me: DevTeamMember): List[CustomTool] = List(
    CustomTool(
      ToolSpec("get_code", "Read the latest version of the code under review", Nil),
      _ => board.get.map { st =>
        st.latest.fold("Nothing has been submitted yet.") { s =>
          s"Version ${s.version}. Changes: ${s.changes}\n\n${numbered(s.code)}"
        }
      }
    ),
    CustomTool(
      ToolSpec("post_review", "Post your review of the latest version",
        List(ToolParam("verdict", "APPROVE or REQUEST_CHANGES"), ToolParam("comments", "numbered review comments"))),
      args =>
        ReviewVerdict.parse(args.getOrElse("verdict", "")) match
          case None => IO.pure("Error: verdict must be APPROVE or REQUEST_CHANGES")
          case Some(v) =>
            board.review(Review(me.name.value, v, args.getOrElse("comments", ""))).map {
              case Left(err) => s"Error: $err"
              case Right(s)  => s"Recorded ${v.wire} on version ${s.version}. Now tell ${author.name.value} with chat_with_agent."
            }
    )
  )

  /** Code kèm số dòng ("  12| ..."), để reviewer ghi `[L12]` đúng dòng. */
  def numbered(code: String): String =
    val lines = code.linesIterator.toVector
    val width = lines.size.toString.length
    lines.zipWithIndex.map((l, i) => s"%${width}d| %s".format(i + 1, l)).mkString("\n")

  /** Câu trả lời của `review_status`: viết cho LLM đọc, nên nói rõ bước tiếp theo. */
  def statusReport(st: ReviewBoardState): String = st.latest match
    case None => "Nothing submitted yet. Write the code and call submit_code."
    case Some(s) =>
      val lines = st.reviewers.map { r =>
        s.reviews.get(r).fold(s"- $r: (not reviewed yet)")(rv => s"- $r: ${rv.verdict.wire}\n${rv.comments.linesIterator.map("    " + _).mkString("\n")}")
      }
      val next = st.status match
        case ReviewStatus.InReview         => s"Still waiting for: ${st.waitingFor(s).mkString(", ")}. Do nothing until they reply."
        case ReviewStatus.ChangesRequested => "Every reviewer has reviewed and changes were requested: fix every comment, submit_code the new version and ask all reviewers again."
        case ReviewStatus.Approved         => "Everyone APPROVED. Tell your user with contact_human."
        case ReviewStatus.Idle             => ""
      s"Version ${s.version} (${s.reviews.size}/${st.reviewers.size} reviewed):\n${lines.mkString("\n")}\nNEXT: $next"

  // ---------------- Lắp ráp ----------------

  private def spec(m: DevTeamMember, prompt: String, label: String, role: AgentRole, contacts: List[DevTeamMember]): AgentSpec =
    AgentSpec(m.name, label, prompt, s"${m.title}. Focus: ${m.focus}", ContactRule.Only(contacts.map(_.name).toSet), role)

  /** @param engineFor engine riêng cho từng thành viên (khi thành viên đó dùng LLM khác `MAHILO_LLM`)
    * @param labelFor  nhãn hiện trên tab, vd "gemini · gemini-flash-latest" hoặc "giả lập · vai ChatGPT"
    */
  def definitions(
      board: ReviewBoard,
      engineFor: DevTeamMember => Option[AgentEngine] = _ => None,
      labelFor: DevTeamMember => String = _.persona
  ): List[AgentDefinition] =
    AgentDefinition(spec(author, authorPrompt, labelFor(author), AgentRole.Orchestrator, reviewers), authorTools(board), engineFor(author)) ::
      reviewers.map(m =>
        AgentDefinition(spec(m, reviewerPrompt(m), labelFor(m), AgentRole.Expert, List(author)), reviewerTools(board, m), engineFor(m))
      )

  val startActive: List[AgentName] = members.map(_.name)
