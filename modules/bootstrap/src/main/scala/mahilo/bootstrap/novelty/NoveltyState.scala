package mahilo.bootstrap.novelty

import mahilo.bootstrap.research.{Artifact, SignOff, SignOffVerdict}

/** Một ý kiến trên bảng: ai, giai đoạn nào, vòng mấy (0 cho quan điểm), nội dung. */
final case class Entry(member: String, stage: NoveltyStage, round: Int, content: String):
  def column: String = NoveltyState.column(stage, round)

/** Dữ liệu của bảng thẩm định.
  *
  * @param round   vòng phản biện hiện tại (1..rounds) khi đang ở critique / rebuttal
  * @param dossiers các bản hồ sơ bằng chứng, kèm chữ ký
  */
final case class NoveltyState(
    roster: NoveltyRoster,
    inquiryId: Int = 0,
    question: String = "",
    stage: NoveltyStage = NoveltyStage.Idle,
    round: Int = 0,
    entries: Vector[Entry] = Vector.empty,
    dossiers: Vector[Artifact] = Vector.empty
):
  def latest: Option[Artifact] = dossiers.lastOption

  /** Mã giai đoạn có kèm vòng, vd `critique-2` (dùng trong JSON, giao diện, bộ não giả lập). */
  def phaseId: String = NoveltyState.column(stage, round)

  def entriesIn(stage: NoveltyStage, round: Int): Vector[Entry] = entries.filter(e => e.stage == stage && e.round == round)

  /** Kết thúc mà mọi người cùng APPROVE bản cuối. */
  def consensus: Boolean =
    stage == NoveltyStage.Done && latest.exists(a => roster.signers.forall(m => a.signOffs.get(m).exists(_.verdict == SignOffVerdict.Approve)))

  def waitingFor: List[String] = stage match
    case s if s.isDiscussion => roster.expected(s).filterNot(m => entriesIn(s, round).exists(_.member == m))
    case NoveltyStage.Synthesis => List(roster.writer)
    case NoveltyStage.SignOff   => roster.signers.filterNot(m => latest.exists(_.signOffs.contains(m)))
    case _                      => Nil

  def open(question: String): Either[String, NoveltyState] =
    if stage != NoveltyStage.Idle && stage != NoveltyStage.Done then Left(s"Inquiry $inquiryId is still in phase '$phaseId'. Finish it first.")
    else if question.trim.isEmpty then Left("question is empty")
    else Right(NoveltyState(roster, inquiryId + 1, question.trim, NoveltyStage.Positions, 0))

  def contribute(member: String, content: String): Either[String, NoveltyState] =
    if !stage.isDiscussion then Left(s"Phase is '$phaseId': there is nothing to post with post_contribution now.")
    else if !roster.expected(stage).contains(member) then Left(s"$member has no part in phase '$phaseId' (waiting for: ${waitingFor.mkString(", ")}).")
    else if content.trim.isEmpty then Left("content is empty")
    else
      val kept = entries.filterNot(e => e.stage == stage && e.round == round && e.member == member)
      Right(copy(entries = kept :+ Entry(member, stage, round, content.trim)).advanced)

  def submitDossier(member: String, content: String, changes: String): Either[String, NoveltyState] =
    if stage != NoveltyStage.Synthesis then Left(s"Phase is '$phaseId', not 'synthesis': it is not time to submit a dossier.")
    else if member != roster.writer then Left(s"Only ${roster.writer} submits the dossier.")
    else if content.trim.isEmpty then Left("content is empty")
    else Right(copy(dossiers = dossiers :+ Artifact(dossiers.size + 1, content.trim, changes.trim), stage = NoveltyStage.SignOff))

  def signOff(s: SignOff): Either[String, NoveltyState] =
    if stage != NoveltyStage.SignOff then Left(s"Phase is '$phaseId', not 'signoff': there is nothing to sign.")
    else if !roster.signers.contains(s.member) then Left(s"${s.member} does not sign the dossier.")
    else Right(copy(dossiers = dossiers.init :+ dossiers.last.withSignOff(s)).advanced)

  private def advanced: NoveltyState =
    if waitingFor.nonEmpty then this
    else stage match
      case NoveltyStage.Positions => copy(stage = NoveltyStage.Critique, round = 1)
      case NoveltyStage.Critique  => copy(stage = NoveltyStage.Rebuttal)
      case NoveltyStage.Rebuttal =>
        if round < roster.rounds then copy(stage = NoveltyStage.Critique, round = round + 1)
        else copy(stage = NoveltyStage.Synthesis, round = 0)
      case NoveltyStage.SignOff =>
        val approved = latest.exists(_.signOffs.values.forall(_.verdict == SignOffVerdict.Approve))
        if approved || dossiers.size >= roster.maxVersions then copy(stage = NoveltyStage.Done) else copy(stage = NoveltyStage.Synthesis)
      case _ => this

object NoveltyState:
  def column(stage: NoveltyStage, round: Int): String = if stage.hasRound then s"${stage.wire}-$round" else stage.wire
