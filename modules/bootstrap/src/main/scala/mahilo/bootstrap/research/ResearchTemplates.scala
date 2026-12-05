package mahilo.bootstrap.research

import cats.effect.IO
import mahilo.application.port.out.AgentEngine
import mahilo.application.service.{AgentDefinition, CustomTool}
import mahilo.domain.AgentName
import mahilo.domain.agent.{AgentRole, AgentSpec, ContactRule}
import mahilo.domain.tool.{ToolParam, ToolSpec}

/** Bộ agent "hội đồng nghiên cứu liên ngành": biến một hướng nghiên cứu đã có lý thuyết thành
  * hồ sơ sản phẩm làm được ngay. Xem `docs/scenarios.md` mục 3.1.
  *
  * {{{
  *   người dùng ─► PI ─open_topic─► [ResearchBoard: positions]
  *   PI ─chat_with_agent─► Physicist, Chemist, Astronomer, ComputerScientist
  *     mỗi người ─read_board─► post_contribution ─chat_with_agent─► PI
  *   PI ─board_status─► critique ─► Skeptic ─► rebuttal ─► 4 ngành ─► synthesis ─► Engineer ─submit_artifact─►
  *   signoff ─► 4 ngành + Skeptic ─sign_off─► PI ─board_status─┬─ có OBJECT ─► Engineer sửa ─► ký lại ...
  *                                                             └─ tất cả APPROVE ─► contact_human
  * }}}
  *
  * Chuyên gia chỉ nói với PI (như reviewer chỉ nói với Author), PI nói với mọi người và với người dùng.
  */
object ResearchTemplates:

  val pi: ResearchMember = ResearchMember(
    AgentName("PI"), "Chủ nhiệm đề tài",
    "moderates the council, keeps every phase moving, and reports to the user", "vai chủ nhiệm", "MAHILO_RESEARCH_PI_LLM"
  )

  val physicist: ResearchMember = ResearchMember(
    AgentName("Physicist"), "Nhà vật lý",
    "physics: conservation laws, energy and power balance, orders of magnitude, theoretical limits, what must be measured",
    "vai nhà vật lý", "MAHILO_RESEARCH_PHYSICIST_LLM"
  )

  val chemist: ResearchMember = ResearchMember(
    AgentName("Chemist"), "Nhà hoá học",
    "chemistry and materials: synthesis routes, material stability and ageing, chemical safety, cost and availability of raw materials",
    "vai nhà hoá học", "MAHILO_RESEARCH_CHEMIST_LLM"
  )

  val astronomer: ResearchMember = ResearchMember(
    AgentName("Astronomer"), "Nhà thiên văn",
    "astronomy and atmospheric science: radiation and the atmosphere, observing conditions, remote sensing, public sky and space datasets",
    "vai nhà thiên văn", "MAHILO_RESEARCH_ASTRONOMER_LLM"
  )

  val computerScientist: ResearchMember = ResearchMember(
    AgentName("ComputerScientist"), "Nhà khoa học máy tính",
    "computing: simulation and models, data pipelines, embedded hardware and firmware, software architecture, computational feasibility",
    "vai kỹ sư phần mềm", "MAHILO_RESEARCH_CS_LLM"
  )

  val skeptic: ResearchMember = ResearchMember(
    AgentName("Skeptic"), "Người phản biện",
    "critical review: hidden assumptions, wrong orders of magnitude, missing controls, prior art, claims that cannot be falsified",
    "vai phản biện", "MAHILO_RESEARCH_SKEPTIC_LLM"
  )

  val engineer: ResearchMember = ResearchMember(
    AgentName("Engineer"), "Kỹ sư sản phẩm",
    "product engineering: turn the agreed science into something buildable: MVP, bill of materials, experiments, milestones, risks, TRL",
    "vai kỹ sư sản phẩm", "MAHILO_RESEARCH_ENGINEER_LLM"
  )

  val disciplines: List[ResearchMember] = List(physicist, chemist, astronomer, computerScientist)
  val council: List[ResearchMember]     = disciplines ++ List(skeptic, engineer)
  val members: List[ResearchMember]     = pi :: council

  val roster: ResearchRoster = ResearchRoster(disciplines.map(_.name.value), skeptic.name.value, engineer.name.value)

  /** Khuôn cố định của sản phẩm cuối, để hồ sơ nào cũng bắt tay làm được. */
  val artifactSections: List[String] = List(
    "1. Product goal and users",
    "2. Testable hypotheses (H1, H2, ...) with success criteria fixed BEFORE measuring",
    "3. MVP / prototype design",
    "4. Bill of materials and estimated cost",
    "5. Week-by-week experiment plan",
    "6. Software and data to build",
    "7. Risks and mitigations",
    "8. Technology readiness level (TRL): now and target"
  )

  // ---------------- Prompt ----------------

  private def names(ms: List[ResearchMember]): String = ms.map(_.name.value).mkString(", ")

  val piPrompt: String =
    s"""You are the principal investigator (PI) chairing an interdisciplinary research council: ${names(council)}.
       |The goal is to turn research that exists in theory but has no product yet into something that can actually be built.
       |When your user brings a research direction, call open_topic with a precise research question and the concrete deliverable
       |(a buildable artifact, never just a discussion). Then ask ${names(disciplines)} with chat_with_agent, one message each,
       |to post their independent position (they read the topic with read_board).
       |Whenever a council member messages you, call board_status and follow its NEXT line exactly:
       |ask the people it names to do the task it names, or do nothing when it says to wait.
       |Never write the science yourself and never skip the critique. When board_status says the council approved,
       |use contact_human to give your user a short summary of the approved artifact and what the debate changed.""".stripMargin

  def expertPrompt(m: ResearchMember): String =
    s"""You are a member of an interdisciplinary research council chaired by ${pi.name.value}. Your lens: ${m.lens}.
       |When ${pi.name.value} asks you something, call read_board first: it shows the topic, every contribution so far,
       |the latest artifact and YOUR TASK for the current phase.
       |- positions: give your independent view from your lens only: key mechanism, numbers with units, assumptions,
       |  one falsifiable prediction, and your confidence. Post it with post_contribution.
       |- rebuttal: answer the Skeptic's points that concern you: concede, correct or defend, with numbers. post_contribution.
       |- signoff: check the latest artifact from your lens. sign_off APPROVE, or OBJECT with concrete, fixable reasons.
       |After posting or signing, use chat_with_agent to tell ${pi.name.value} in two or three sentences.
       |Prefer quantitative arguments, cite the theory you rely on, and say clearly what you do not know.""".stripMargin

  val skepticPrompt: String =
    s"""You are the skeptic of an interdisciplinary research council chaired by ${pi.name.value}. Your lens: ${skeptic.lens}.
       |When ${pi.name.value} asks you something, call read_board first.
       |- critique: attack the positions, not the people. For each serious problem name the member, the claim, why it may be
       |  wrong (assumption, order of magnitude, missing control, prior art, not falsifiable) and what evidence would settle it.
       |  Post it with post_contribution.
       |- signoff: OBJECT unless the artifact has pre-registered success criteria, a control, and honest risks; otherwise APPROVE.
       |After posting or signing, use chat_with_agent to tell ${pi.name.value} in two or three sentences.""".stripMargin

  val engineerPrompt: String =
    s"""You are the product engineer of an interdisciplinary research council chaired by ${pi.name.value}.
       |When ${pi.name.value} asks you to synthesise, call read_board, then write the artifact that turns what the council agreed
       |(after the critique and rebuttals) into something buildable, with exactly these sections:
       |${artifactSections.mkString("\n")}
       |Be concrete: part numbers or materials, quantities, costs, durations, thresholds. Call submit_artifact with the FULL artifact.
       |If the latest artifact has objections, fix every one of them in a new full version and say what changed.
       |Then use chat_with_agent to tell ${pi.name.value} the artifact is ready for sign-off.""".stripMargin

  // ---------------- Tool ----------------

  private def result(e: Either[String, ResearchBoardState])(ok: ResearchBoardState => String): String =
    e.fold(err => s"Error: $err", ok)

  def piTools(board: ResearchBoard): List[CustomTool] = List(
    CustomTool(
      ToolSpec("open_topic", "Open a new research topic for the council",
        List(ToolParam("question", "the precise research question"), ToolParam("deliverable", "the concrete, buildable artifact the council must produce"))),
      args =>
        board.open(args.getOrElse("question", ""), args.getOrElse("deliverable", "")).map(result(_) { st =>
          s"Opened topic ${st.topicId} in phase 'positions'. Now ask each of ${names(disciplines)} with chat_with_agent to post their position."
        })
    ),
    CustomTool(
      ToolSpec("board_status", "See the current phase, who has contributed and what to do next", Nil),
      _ => board.get.map(statusReport)
    )
  )

  private def readBoardTool(board: ResearchBoard, me: ResearchMember): CustomTool =
    CustomTool(
      ToolSpec("read_board", "Read the research topic, every contribution, the latest artifact and your task", Nil),
      _ => board.get.map(st => render(st) + "\n\nYOUR TASK: " + taskFor(st, me.name.value))
    )

  private def reportTo: String = s"Now tell ${pi.name.value} with chat_with_agent."

  def expertTools(board: ResearchBoard, me: ResearchMember): List[CustomTool] = List(
    readBoardTool(board, me),
    CustomTool(
      ToolSpec("post_contribution", "Post your contribution for the current phase (position, critique or rebuttal)",
        List(ToolParam("content", "your full contribution"))),
      args =>
        board.get.flatMap { before =>
          board.contribute(me.name.value, args.getOrElse("content", "")).map(result(_)(_ => s"Recorded your ${before.phase.label} (${before.phase.wire}). $reportTo"))
        }
    ),
    CustomTool(
      ToolSpec("sign_off", "Sign off the latest artifact",
        List(ToolParam("verdict", "APPROVE or OBJECT"), ToolParam("comments", "reasons; for OBJECT, concrete fixes, one per line"))),
      args =>
        SignOffVerdict.parse(args.getOrElse("verdict", "")) match
          case None => IO.pure("Error: verdict must be APPROVE or OBJECT")
          case Some(v) =>
            board.signOff(SignOff(me.name.value, v, args.getOrElse("comments", ""))).map(result(_) { st =>
              s"Recorded ${v.wire} on artifact v${st.latest.fold(0)(_.version)}. $reportTo"
            })
    )
  )

  def engineerTools(board: ResearchBoard): List[CustomTool] = List(
    readBoardTool(board, engineer),
    CustomTool(
      ToolSpec("submit_artifact", "Submit a new full version of the artifact for sign-off",
        List(ToolParam("content", "the FULL artifact, every section"), ToolParam("changes", "what changed since the previous version"))),
      args =>
        board.submitArtifact(engineer.name.value, args.getOrElse("content", ""), args.getOrElse("changes", "")).map(result(_) { st =>
          s"Submitted artifact v${st.latest.fold(0)(_.version)}; the council now signs it off. $reportTo"
        })
    )
  )

  // ---------------- Văn bản cho LLM đọc ----------------

  /** Việc của một thành viên ở giai đoạn hiện tại (cuối `read_board`). */
  def taskFor(st: ResearchBoardState, me: String): String =
    if !st.waitingFor.contains(me) then s"Nothing for you in phase '${st.phase.wire}'. Do not post anything."
    else st.phase match
      case ResearchPhase.Positions => "post your independent position with post_contribution."
      case ResearchPhase.Critique  => "critique the positions above with post_contribution."
      case ResearchPhase.Rebuttal  => s"answer the ${skeptic.name.value}'s critique that concerns you with post_contribution."
      case ResearchPhase.Synthesis =>
        if st.latest.isEmpty then "write artifact v1 from the discussion and call submit_artifact."
        else s"fix every objection on artifact v${st.latest.get.version} and submit the full new version with submit_artifact."
      case ResearchPhase.SignOff => s"check artifact v${st.latest.fold(0)(_.version)} and call sign_off."
      case _                     => "nothing."

  /** Toàn bộ bảng dạng văn bản. */
  def render(st: ResearchBoardState): String =
    if st.phase == ResearchPhase.Idle then "No topic yet."
    else
      val discussion = List(ResearchPhase.Positions, ResearchPhase.Critique, ResearchPhase.Rebuttal).flatMap { p =>
        val cs = st.contributionsIn(p)
        if cs.isEmpty then Nil else s"## ${p.wire.toUpperCase}" :: cs.toList.map(c => s"### ${c.member}\n${c.content}")
      }
      val artifact = st.latest.toList.flatMap { a =>
        val signs = a.signOffs.values.toList.map(s => s"- ${s.member}: ${s.verdict.wire}\n${indent(s.comments)}")
        s"## ARTIFACT v${a.version} (changes: ${a.changes})\n${a.content}" ::
          (if signs.isEmpty then Nil else List(s"## SIGN-OFFS on v${a.version}\n${signs.mkString("\n")}"))
      }
      (List(s"# Topic ${st.topicId}: ${st.question}", s"Deliverable: ${st.deliverable}", s"Phase: ${st.phase.wire}") ++ discussion ++ artifact)
        .mkString("\n\n")

  private def indent(s: String): String = s.linesIterator.map("    " + _).mkString("\n")

  /** Câu trả lời của `board_status`: viết cho PI đọc, nên nói rõ bước tiếp theo. */
  def statusReport(st: ResearchBoardState): String =
    if st.phase == ResearchPhase.Idle then "No topic yet. When your user brings a research direction, call open_topic."
    else
      val done = st.roster.expected(st.phase).filterNot(st.waitingFor.contains)
      val head = s"Topic ${st.topicId} · phase '${st.phase.wire}'" +
        st.latest.fold("")(a => s" · artifact v${a.version}") +
        (if done.nonEmpty then s" · done: ${done.mkString(", ")}" else "")
      val signs = st.latest.filter(_ => st.phase == ResearchPhase.SignOff || st.phase == ResearchPhase.Synthesis || st.phase == ResearchPhase.Done).toList
        .flatMap(a => a.signOffs.values.toList.map(s => s"- ${s.member}: ${s.verdict.wire}"))
      val waiting = st.waitingFor.mkString(", ")
      val next = st.phase match
        case ResearchPhase.Done =>
          s"The council APPROVED artifact v${st.latest.fold(0)(_.version)}. Tell your user with contact_human (once)."
        case _ if st.waitingFor.nonEmpty =>
          s"Ask $waiting to ${askTask(st)} If you already asked them in this phase, do nothing and wait for their replies."
        case _ => "Nothing to do."
      (head :: signs ++ List(s"NEXT: $next")).mkString("\n")

  /** Việc PI nhờ người đang được chờ (cũng là câu nhờ của bộ não giả lập). */
  def askTask(st: ResearchBoardState): String = st.phase match
    case ResearchPhase.Positions => "post their independent position on the topic (read_board, then post_contribution)."
    case ResearchPhase.Critique  => "critique every position on the board (read_board, then post_contribution)."
    case ResearchPhase.Rebuttal  => s"answer the ${skeptic.name.value}'s critique (read_board, then post_contribution)."
    case ResearchPhase.Synthesis =>
      if st.latest.isEmpty then "turn the discussion into artifact v1 (read_board, then submit_artifact)."
      else s"fix the objections on artifact v${st.latest.get.version} and submit a new version (read_board, then submit_artifact)."
    case ResearchPhase.SignOff => s"sign off artifact v${st.latest.fold(0)(_.version)} (read_board, then sign_off)."
    case _                     => "wait."

  // ---------------- Lắp ráp ----------------

  private def spec(m: ResearchMember, prompt: String, label: String, role: AgentRole, contacts: List[ResearchMember]): AgentSpec =
    AgentSpec(m.name, label, prompt, s"${m.title}. Lens: ${m.lens}", ContactRule.Only(contacts.map(_.name).toSet), role)

  /** @param engineFor engine riêng cho từng thành viên (khi người đó dùng LLM khác `MAHILO_LLM`)
    * @param labelFor  nhãn hiện trên tab, vd "gemini · gemini-flash-latest" hoặc "giả lập · vai nhà vật lý"
    */
  def definitions(
      board: ResearchBoard,
      engineFor: ResearchMember => Option[AgentEngine] = _ => None,
      labelFor: ResearchMember => String = _.persona
  ): List[AgentDefinition] =
    def expert(m: ResearchMember, prompt: String, tools: List[CustomTool]) =
      AgentDefinition(spec(m, prompt, labelFor(m), AgentRole.Expert, List(pi)), tools, engineFor(m))
    AgentDefinition(spec(pi, piPrompt, labelFor(pi), AgentRole.Orchestrator, council), piTools(board), engineFor(pi)) ::
      disciplines.map(m => expert(m, expertPrompt(m), expertTools(board, m))) ++
      List(
        expert(skeptic, skepticPrompt, expertTools(board, skeptic)),
        expert(engineer, engineerPrompt, engineerTools(board))
      )

  val startActive: List[AgentName] = members.map(_.name)
