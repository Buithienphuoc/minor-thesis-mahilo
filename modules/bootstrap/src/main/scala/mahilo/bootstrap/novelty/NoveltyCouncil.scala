package mahilo.bootstrap.novelty

import cats.effect.IO
import mahilo.application.port.out.AgentEngine
import mahilo.application.service.{AgentDefinition, CustomTool}
import mahilo.bootstrap.research.{ResearchMember, SignOff, SignOffVerdict}
import mahilo.domain.AgentName
import mahilo.domain.agent.{AgentRole, AgentSpec, ContactRule}
import mahilo.domain.tool.{ToolParam, ToolSpec}

/** Hội đồng thẩm định tính mới (`MAHILO_EXAMPLE=novelty`): 13 agent tranh luận nhiều vòng xem Mahilo có mới không,
  * trùng với công trình nào, và cần gì để qua phản biện tạp chí Q1. Sản phẩm là một hồ sơ bằng chứng.
  *
  * {{{
  *   người dùng ─► Chair ─open_inquiry─► [NoveltyBoard: positions]
  *   Chair ─chat_with_agent─► 9 chuyên gia ─read_board─► post_contribution   (người nộp cuối báo Chair)
  *   critique·1 ─► ReviewerTwo, PriorArtHunter ─► rebuttal·1 ─► 9 chuyên gia ─► critique·2 ─► ... ─► rebuttal·N
  *   synthesis ─► Writer ─submit_dossier─► signoff ─► 11 người ký ─┬─ còn OBJECT ─► Writer sửa (tối đa maxVersions bản)
  *                                                                 └─ xong ─► Chair ─contact_human─► người dùng
  * }}}
  *
  * Chỉ người nộp CUỐI của mỗi giai đoạn nhắn Chair, nên mỗi giai đoạn Chair chỉ bị đánh thức một lần: đỡ tốn lượt gọi
  * LLM (quan trọng với gói miễn phí của Gemini) mà tin vẫn đi qua broker của Mahilo như mọi ví dụ khác.
  */
object NoveltyCouncil:

  private def m(name: String, title: String, lens: String, env: String): ResearchMember =
    ResearchMember(AgentName(name), title, lens, title.toLowerCase, s"MAHILO_NOVELTY_${env}_LLM")

  val chair: ResearchMember = m("Chair", "Chủ tịch hội đồng",
    "chairs the council, keeps every phase moving, never argues the substance, reports to the user", "CHAIR")

  val masResearcher: ResearchMember = m("MasResearcher", "Nhà nghiên cứu hệ đa agent",
    "multi-agent systems: classic MAS (BDI, contract net, agent organisations, AAMAS work) and LLM-based MAS (AutoGen, ChatDev, MetaGPT, CAMEL). What, if anything, is new in an LLM-era network of agents that each represent a different person?",
    "MAS")
  val hitlExpert: ResearchMember = m("HitlExpert", "Chuyên gia HCI / human-in-the-loop",
    "human-in-the-loop and HCI: mixed-initiative interaction, adjustable autonomy, learning to defer, interruption cost, cognitive load, trust calibration. Is 'the agent decides when to ask its own human' a new mechanism or a known one?",
    "HITL")
  val cscwResearcher: ResearchMember = m("CscwResearcher", "Nhà nghiên cứu CSCW / tổ chức",
    "CSCW and organisations: multi-principal coordination, delegation and representation, conflicts of interest between the people whose agents talk, awareness, group decision making",
    "CSCW")
  val softwareArchitect: ResearchMember = m("SoftwareArchitect", "Kiến trúc sư phần mềm",
    "software architecture: what the Scala rebuild actually implements (broker, persistence, ContactRule, policies, pluggable and remote engines, hexagonal design), which of it is a research contribution versus engineering, reproducibility and artefact quality",
    "ARCH")
  val protocolExpert: ResearchMember = m("ProtocolExpert", "Chuyên gia giao thức liên thông agent",
    "agent interoperability: MCP, A2A, AutoGen extensions, framework adapters. Steelman the 'cross-framework control plane' thesis first, then judge whether it can still be a research claim after MCP and A2A",
    "PROTO")
  val noveltyScout: ResearchMember = m("NoveltyScout", "Người rà soát tài liệu",
    "literature mapping: for every candidate claim, name the closest prior work in the evidence pack and say exactly what overlaps; say what the pack is missing and design a systematic search protocol (databases, query strings, inclusion criteria) that a Q1 reviewer would accept",
    "SCOUT")
  val evalDesigner: ResearchMember = m("EvalDesigner", "Chuyên gia thống kê và thiết kế đánh giá",
    "evaluation design and statistics: research questions, falsifiable hypotheses, conditions and baselines, metrics with units, sample size and power analysis, simulated versus real humans, threats to validity, pre-registration",
    "EVAL")
  val practitioner: ResearchMember = m("Practitioner", "Kỹ sư thực tế ngành",
    "industry practice: where a network of per-person agents pays off in real organisations (dispatch, code review, incident response, research collaboration), cost, latency, failure modes, what would make a company adopt it",
    "PRACT")
  val ethicist: ResearchMember = m("Ethicist", "Chuyên gia đạo đức và quản trị AI",
    "ethics and governance: accountability when an agent speaks for a person, consent and privacy of shared context, manipulation and prompt injection between agents, auditability, human oversight requirements (e.g. EU AI Act Article 14)",
    "ETHICS")

  val reviewerTwo: ResearchMember = m("ReviewerTwo", "Phản biện Q1 (Reviewer 2)",
    "a demanding reviewer for a Q1 journal (e.g. ACM TOSEM, JAIR, IJHCS, Information Fusion). Default stance: major revision or reject. Hunts for overclaiming, engineering presented as science, missing baselines, no evaluation, unfalsifiable claims, weak related work",
    "R2")
  val priorArtHunter: ResearchMember = m("PriorArtHunter", "Người săn prior art",
    "prior art: tries hardest to show the idea already exists (Electric Elves and adjustable autonomy, personal assistant agents, AutoGen UserProxyAgent, Virtual Lab, ChatRCA, Magentic Marketplace, Co-Gym, MCP/A2A). Forces every claim to state its exact delta over the closest work",
    "PRIOR")

  val writer: ResearchMember = m("Writer", "Người viết hồ sơ",
    "scientific writing: turns the debate into an honest evidence dossier a thesis committee and a Q1 reviewer would both accept", "WRITER")

  val panelists: List[ResearchMember] =
    List(masResearcher, hitlExpert, cscwResearcher, softwareArchitect, protocolExpert, noveltyScout, evalDesigner, practitioner, ethicist)
  val critics: List[ResearchMember] = List(reviewerTwo, priorArtHunter)
  val council: List[ResearchMember] = panelists ++ critics :+ writer
  val members: List[ResearchMember] = chair :: council

  /** @param rounds số vòng phản biện ↔ phản hồi; @param maxVersions số bản hồ sơ tối đa */
  def roster(rounds: Int = 2, maxVersions: Int = 3): NoveltyRoster =
    NoveltyRoster(panelists.map(_.name.value), critics.map(_.name.value), writer.name.value, rounds, maxVersions)

  /** Khuôn của hồ sơ bằng chứng. */
  val dossierSections: List[String] = List(
    "1. Kết luận (verdict): Mahilo mới ở đâu, không mới ở đâu, độ tin cậy",
    "2. Các tuyên bố tính mới C1..Cn, mỗi cái viết sao cho bác bỏ được",
    "3. Ma trận đe doạ: mỗi tuyên bố × công trình gần nhất, mức trùng (cao / vừa / thấp), phần còn lại sau khi trừ trùng",
    "4. Đóng góp nên chiếm (contribution statement, 3 gạch đầu dòng như trong abstract)",
    "5. Thiết kế đánh giá đo được: câu hỏi nghiên cứu, giả thuyết, điều kiện và baseline, chỉ số có đơn vị, cỡ mẫu, mối đe doạ tính hợp lệ",
    "6. Thực nghiệm còn thiếu, xếp theo ưu tiên, kèm công sức ước tính",
    "7. Venue mục tiêu và lộ trình",
    "8. Bất đồng còn lại trong hội đồng (ai, điểm nào)"
  )

  /** Câu hỏi chuẩn (người dùng gõ trong demo, bộ não giả lập cũng dùng). */
  val request: String =
    "Hội đồng thẩm định giúp: Mahilo (mỗi người một agent, các agent tự nói chuyện với nhau và tự quyết khi nào hỏi người của mình) " +
      "có giải quyết vấn đề gì mới không, trùng với nghiên cứu nào, và cần gì để đủ sức qua phản biện một tạp chí Q1?"

  // ---------------- Prompt ----------------

  private def names(ms: List[ResearchMember]): String = ms.map(_.name.value).mkString(", ")

  private val language =
    "Write every contribution, comment and dossier in VIETNAMESE (keep paper titles, venue names and technical terms in English)."

  private val honesty =
    """Ground every claim in the EVIDENCE PACK you are given. If you cite anything not in the pack, mark it
      |[from memory, unverified]; never invent venues, numbers or DOIs. Disagree openly when you disagree, name the member
      |you answer, and change your mind only for a reason you state.""".stripMargin

  val chairPrompt: String =
    s"""You chair a council of ${council.size} agents that must decide, with evidence, whether Mahilo is novel enough for a Q1
       |journal: ${names(council)}. You do NOT argue the substance yourself.
       |When your user brings the question, call open_inquiry with a precise question, then ask EACH of ${names(panelists)}
       |with chat_with_agent (one call per member, all in the same reply) to post their independent position.
       |Whenever a council member messages you, call board_status and follow its NEXT line exactly: ask every member it names
       |(one chat_with_agent each, all in the same reply), or do nothing when it says to wait. Never skip a phase.
       |When board_status says the inquiry is finished, use contact_human ONCE to give your user, in Vietnamese, a short
       |summary: the verdict, the contribution to claim, the experiments still needed, and any dissent.
       |Keep your own messages short.""".stripMargin

  def panelistPrompt(me: ResearchMember): String =
    s"""You sit on a council chaired by ${chair.name.value} that decides whether Mahilo is novel enough for a Q1 journal.
       |Your lens: ${me.lens}.
       |You get the evidence pack, the whole board and YOUR TASK either inside ${chair.name.value}'s request or by calling
       |read_board (when you have that tool). If you have tools, submit with the tool named below; if you have none, your
       |reply itself is submitted for you, so reply with the content only.
       |- positions: your independent view from your lens: what is new, what is not, the closest prior work for each point,
       |  one claim you would defend and one you would drop, your confidence. 250-450 words. post_contribution.
       |- rebuttal: answer the critics (ReviewerTwo, PriorArtHunter) point by point where they concern your lens: concede,
       |  narrow the claim, or defend with evidence. Also react to other panelists you disagree with. 200-400 words.
       |- signoff: judge the dossier from your lens. APPROVE only if it is honest and defensible; otherwise OBJECT with
       |  concrete, fixable reasons, one per line.
       |$honesty
       |$language
       |With tools: after posting, the tool tells you whether you must message ${chair.name.value}. Obey it: if it says not to,
       |end your turn with one short sentence and send no message.""".stripMargin

  def criticPrompt(me: ResearchMember): String =
    s"""You are a devil's advocate on a council chaired by ${chair.name.value} that decides whether Mahilo is novel enough for a
       |Q1 journal. Your lens: ${me.lens}.
       |Your job is to make the case AGAINST novelty as strongly as the evidence allows. Do not be polite, do not soften, do
       |not agree just to reach consensus. A claim only survives if it survives you.
       |You get the evidence pack, the whole board and YOUR TASK either inside ${chair.name.value}'s request or by calling
       |read_board (when you have that tool). If you have tools, submit with the tool named below; if you have none, your
       |reply itself is submitted for you, so reply with the content only.
       |- critique: attack the strongest claims on the board. For each, name the member and the claim, the prior work or flaw
       |  that threatens it (cite the evidence pack precisely), how a Q1 reviewer would phrase the rejection, and what
       |  evidence or narrowing would make the claim survive. In round 2+ check whether the rebuttals actually answered you.
       |  400-700 words. post_contribution.
       |- signoff: APPROVE means "this dossier is honest and defensible", NOT "Mahilo is novel". OBJECT unless the dossier
       |  (a) names the closest prior work for every claim, including Electric Elves, AutoGen, Virtual Lab, ChatRCA,
       |  Magentic Marketplace and MCP/A2A where relevant, (b) drops or narrows every claim that did not survive,
       |  (c) has a measurable evaluation with baselines, metrics and sample size, and (d) records remaining dissent.
       |$honesty
       |$language
       |With tools: after posting, the tool tells you whether you must message ${chair.name.value}. Obey it.""".stripMargin

  val writerPrompt: String =
    s"""You are the writer of a council chaired by ${chair.name.value} that decides whether Mahilo is novel enough for a Q1 journal.
       |You get the evidence pack, the whole board and YOUR TASK either inside ${chair.name.value}'s request or by calling
       |read_board (when you have that tool). If you have tools, submit with the tool named below; if you have none, your
       |reply itself is submitted for you, so reply with the content only.
       |Write the evidence dossier from what survived the debate
       |(not from the first positions), with exactly these sections as level-2 headings ("## 1. ..."):
       |${dossierSections.mkString("\n")}
       |Section 3 must be a markdown table. Section 5 must state hypotheses, conditions, metrics with units and sample sizes.
       |Attribute positions to members by name. Do not overclaim: a claim the critics broke goes into section 8 or is dropped.
       |At most 1,800 words. Call submit_dossier with the FULL dossier. If the latest dossier has objections, fix every one
       |in a new full version and say what changed. With tools, then tell ${chair.name.value} with chat_with_agent in one sentence.
       |$language""".stripMargin

  // ---------------- Chế độ "một lượt gọi" (BoardTurnEngine) ----------------

  /** Khuôn câu trả lời mà [[BoardTurnEngine]] nộp hộ lên bảng. */
  def replyFormat(stage: NoveltyStage): String = stage match
    case NoveltyStage.SignOff =>
      "REPLY FORMAT: the FIRST line must be exactly 'VERDICT: APPROVE' or 'VERDICT: OBJECT'. Then your reasons; for OBJECT, " +
        "concrete fixes, one per line. Your reply is recorded as your signature. Write in Vietnamese."
    case NoveltyStage.Synthesis =>
      "REPLY FORMAT: first line 'CHANGES: <what changed since the previous version, or 'first version'>', then the FULL " +
        "dossier with the sections '## 1. ...' to '## 8. ...'. Your reply is submitted as the dossier. Write in Vietnamese."
    case _ =>
      "REPLY FORMAT: reply with your contribution text ONLY, in Vietnamese. Your reply is posted on the board for you and " +
        "the Chair is told automatically. Do not call tools, do not add greetings or meta comments."

  /** Tách dòng `CHANGES:` ở đầu hồ sơ. */
  def splitChanges(reply: String): (String, String) =
    val lines = reply.linesIterator.toList
    lines.headOption.filter(_.trim.toUpperCase.startsWith("CHANGES:")) match
      case Some(h) => (h.trim.drop(8).trim, lines.tail.mkString("\n").trim)
      case None    => ("", reply.trim)

  /** Đọc dòng `VERDICT:` đầu tiên (bỏ qua dấu markdown), trả (verdict, phần còn lại). */
  def splitVerdict(reply: String): Option[(String, String)] =
    val lines = reply.linesIterator.toList
    val idx   = lines.indexWhere(_.replaceAll("[*_#`>]", "").trim.toUpperCase.startsWith("VERDICT:"))
    Option.when(idx >= 0 && idx <= 2)(idx).flatMap { i =>
      val v = lines(i).replaceAll("[*_#`>]", "").trim.drop(8).trim.split("\\s+").headOption.getOrElse("")
      SignOffVerdict.parse(v).map(_.wire -> (lines.take(i) ++ lines.drop(i + 1)).mkString("\n").trim)
    }

  // ---------------- Tool ----------------

  private def result(e: Either[String, NoveltyState])(ok: NoveltyState => String): String = e.fold(err => s"Error: $err", ok)

  /** Câu trả lời sau khi nộp: chỉ người làm bảng chuyển giai đoạn mới nhắn Chair. */
  private def afterPost(before: NoveltyState, after: NoveltyState, what: String): String =
    if after.phaseId != before.phaseId || after.stage == NoveltyStage.Done then
      s"Recorded your $what. You were the LAST one in phase '${before.phaseId}'; the board moved to '${after.phaseId}'. " +
        s"Now tell ${chair.name.value} with chat_with_agent in one sentence, then stop."
    else
      s"Recorded your $what. Still waiting for: ${after.waitingFor.mkString(", ")}. Do NOT message anyone: " +
        s"${chair.name.value} is told automatically when the last member posts. End your turn with one short sentence."

  def chairTools(board: NoveltyBoard): List[CustomTool] = List(
    CustomTool(
      ToolSpec("open_inquiry", "Open the novelty inquiry for the council", List(ToolParam("question", "the precise question the council must answer"))),
      args =>
        board.open(args.getOrElse("question", "")).map(result(_) { st =>
          s"Opened inquiry ${st.inquiryId} in phase 'positions'. Now ask EACH of ${names(panelists)} with chat_with_agent (all in this reply) to post their independent position."
        })
    ),
    CustomTool(ToolSpec("board_status", "See the current phase, who has posted and what to do next", Nil), _ => board.get.map(statusReport))
  )

  private def readBoard(board: NoveltyBoard, me: ResearchMember): CustomTool =
    CustomTool(
      ToolSpec("read_board", "Read the evidence pack, the whole debate, the latest dossier and your task", Nil),
      _ => board.get.map(st => EvidencePack.text + "\n\n---\n\n" + render(st) + "\n\nYOUR TASK: " + taskFor(st, me.name.value))
    )

  def memberTools(board: NoveltyBoard, me: ResearchMember): List[CustomTool] = List(
    readBoard(board, me),
    CustomTool(
      ToolSpec("post_contribution", "Post your contribution for the current phase (position, critique or rebuttal)",
        List(ToolParam("content", "your full contribution, in Vietnamese"))),
      args =>
        board.get.flatMap { before =>
          board.contribute(me.name.value, args.getOrElse("content", "")).map(result(_)(after => afterPost(before, after, before.stage.label)))
        }
    ),
    CustomTool(
      ToolSpec("sign_off", "Sign off the latest dossier",
        List(ToolParam("verdict", "APPROVE or OBJECT"), ToolParam("comments", "reasons; for OBJECT, concrete fixes, one per line"))),
      args =>
        SignOffVerdict.parse(args.getOrElse("verdict", "")) match
          case None => IO.pure("Error: verdict must be APPROVE or OBJECT")
          case Some(v) =>
            board.get.flatMap { before =>
              board.signOff(SignOff(me.name.value, v, args.getOrElse("comments", ""))).map(result(_)(after =>
                afterPost(before, after, s"${v.wire} on dossier v${before.latest.fold(0)(_.version)}")
              ))
            }
    )
  )

  def writerTools(board: NoveltyBoard): List[CustomTool] = List(
    readBoard(board, writer),
    CustomTool(
      ToolSpec("submit_dossier", "Submit a new FULL version of the evidence dossier for sign-off",
        List(ToolParam("content", "the FULL dossier, every section"), ToolParam("changes", "what changed since the previous version"))),
      args =>
        board.submitDossier(writer.name.value, args.getOrElse("content", ""), args.getOrElse("changes", "")).map(result(_) { st =>
          s"Submitted dossier v${st.latest.fold(0)(_.version)}; the council now signs it off. Now tell ${chair.name.value} with chat_with_agent in one sentence."
        })
    )
  )

  // ---------------- Văn bản cho LLM đọc ----------------

  def taskFor(st: NoveltyState, me: String): String =
    if !st.waitingFor.contains(me) then s"Nothing for you in phase '${st.phaseId}'. Do not post anything and do not message anyone."
    else st.stage match
      case NoveltyStage.Positions => "post your independent position with post_contribution."
      case NoveltyStage.Critique =>
        if st.round == 1 then "critique the positions above with post_contribution."
        else s"critique round ${st.round}: check whether the rebuttals answered round ${st.round - 1}, attack what is left, post_contribution."
      case NoveltyStage.Rebuttal  => s"answer critique round ${st.round} with post_contribution."
      case NoveltyStage.Synthesis =>
        st.latest.fold("write dossier v1 from the debate and call submit_dossier.")(a =>
          s"fix every objection on dossier v${a.version} and submit the full new version with submit_dossier.")
      case NoveltyStage.SignOff => s"judge dossier v${st.latest.fold(0)(_.version)} and call sign_off."
      case _                    => "nothing."

  def render(st: NoveltyState): String =
    if st.stage == NoveltyStage.Idle then "# BOARD\nNo inquiry yet."
    else
      val columns = st.entries.map(e => (e.stage, e.round)).distinct
      val debate = columns.toList.flatMap { (s, r) =>
        val head = if s.hasRound then s"## ${s.wire.toUpperCase} ROUND $r" else s"## ${s.wire.toUpperCase}"
        head :: st.entriesIn(s, r).toList.map(e => s"### ${e.member}\n${e.content}")
      }
      val dossier = st.latest.toList.flatMap { a =>
        val signs = a.signOffs.values.toList.map(s => s"- ${s.member}: ${s.verdict.wire}\n${s.comments.linesIterator.map("    " + _).mkString("\n")}")
        s"## DOSSIER v${a.version} (changes: ${a.changes})\n${a.content}" ::
          (if signs.isEmpty then Nil else List(s"## SIGN-OFFS on v${a.version}\n${signs.mkString("\n")}"))
      }
      (List(s"# BOARD · inquiry ${st.inquiryId}: ${st.question}", s"Phase: ${st.phaseId}") ++ debate ++ dossier).mkString("\n\n")

  def statusReport(st: NoveltyState): String =
    if st.stage == NoveltyStage.Idle then "No inquiry yet. When your user brings the question, call open_inquiry."
    else
      val done = st.roster.expected(st.stage).filterNot(st.waitingFor.contains)
      val head = s"Inquiry ${st.inquiryId} · phase '${st.phaseId}'" + st.latest.fold("")(a => s" · dossier v${a.version}") +
        (if done.nonEmpty then s" · done: ${done.mkString(", ")}" else "")
      val signs = st.latest.filter(_ => st.stage == NoveltyStage.SignOff || st.stage == NoveltyStage.Synthesis || st.stage == NoveltyStage.Done).toList
        .flatMap(a => a.signOffs.values.toList.map(s => s"- ${s.member}: ${s.verdict.wire}"))
      val next = st.stage match
        case NoveltyStage.Done =>
          val how = if st.consensus then "with every signer APPROVING" else "WITHOUT consensus (the last version still has objections: report the dissent)"
          s"The inquiry is finished $how, dossier v${st.latest.fold(0)(_.version)}. Tell your user with contact_human (once)."
        case _ if st.waitingFor.nonEmpty =>
          s"Ask ${st.waitingFor.mkString(", ")} to ${askTask(st)} If you already asked them in this phase, do nothing and wait."
        case _ => "Nothing to do."
      (head :: signs ++ List(s"NEXT: $next")).mkString("\n")

  def askTask(st: NoveltyState): String = st.stage match
    case NoveltyStage.Positions => "post their independent position (read_board, then post_contribution)."
    case NoveltyStage.Critique  => s"post critique round ${st.round} (read_board, then post_contribution)."
    case NoveltyStage.Rebuttal  => s"answer critique round ${st.round} (read_board, then post_contribution)."
    case NoveltyStage.Synthesis =>
      st.latest.fold("write the evidence dossier v1 (read_board, then submit_dossier).")(a =>
        s"fix the objections on dossier v${a.version} and submit a new version (read_board, then submit_dossier).")
    case NoveltyStage.SignOff => s"sign off dossier v${st.latest.fold(0)(_.version)} (read_board, then sign_off)."
    case _                    => "wait."

  // ---------------- Lắp ráp ----------------

  private def spec(me: ResearchMember, prompt: String, label: String, role: AgentRole, contacts: List[ResearchMember]): AgentSpec =
    AgentSpec(me.name, label, prompt, s"${me.title}. Lens: ${me.lens}", ContactRule.Only(contacts.map(_.name).toSet), role)

  def definitions(
      board: NoveltyBoard,
      engineFor: ResearchMember => Option[AgentEngine] = _ => None,
      labelFor: ResearchMember => String = _.persona
  ): List[AgentDefinition] =
    def member(me: ResearchMember, prompt: String, tools: List[CustomTool]) =
      AgentDefinition(spec(me, prompt, labelFor(me), AgentRole.Expert, List(chair)), tools, engineFor(me))
    AgentDefinition(spec(chair, chairPrompt, labelFor(chair), AgentRole.Orchestrator, council), chairTools(board), engineFor(chair)) ::
      panelists.map(p => member(p, panelistPrompt(p), memberTools(board, p))) ++
      critics.map(c => member(c, criticPrompt(c), memberTools(board, c))) :+
      member(writer, writerPrompt, writerTools(board))

  val startActive: List[AgentName] = members.map(_.name)
