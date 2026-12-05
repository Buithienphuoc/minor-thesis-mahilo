package mahilo.bootstrap.research

/** Dữ liệu của bảng nghiên cứu cho đề tài hiện tại.
  *
  * @param topicId      đề tài thứ mấy (tăng mỗi lần `open_topic`)
  * @param question     câu hỏi nghiên cứu
  * @param deliverable  sản phẩm cuối hội đồng phải ra
  * @param contributions ý kiến theo thứ tự nộp, mỗi người tối đa một ý kiến mỗi giai đoạn
  * @param artifacts    các phiên bản sản phẩm
  */
final case class ResearchBoardState(
    roster: ResearchRoster,
    topicId: Int = 0,
    question: String = "",
    deliverable: String = "",
    phase: ResearchPhase = ResearchPhase.Idle,
    contributions: Vector[Contribution] = Vector.empty,
    artifacts: Vector[Artifact] = Vector.empty
):

  def latest: Option[Artifact] = artifacts.lastOption

  def contributionsIn(p: ResearchPhase): Vector[Contribution] = contributions.filter(_.phase == p)

  /** Ai còn phải nộp ở giai đoạn hiện tại. */
  def waitingFor: List[String] = phase match
    case p if p.isDiscussion => roster.expected(p).filterNot(m => contributionsIn(p).exists(_.member == m))
    case ResearchPhase.Synthesis => List(roster.engineer)
    case ResearchPhase.SignOff   => roster.expected(phase).filterNot(m => latest.exists(_.signOffs.contains(m)))
    case _                       => Nil

  /** Mở đề tài mới. Chỉ khi chưa có đề tài, hoặc đề tài trước đã được duyệt. */
  def open(question: String, deliverable: String): Either[String, ResearchBoardState] =
    if phase != ResearchPhase.Idle && phase != ResearchPhase.Done then
      Left(s"Topic ${topicId} is still in phase '${phase.wire}'. Finish it before opening a new one.")
    else if question.trim.isEmpty then Left("question is empty")
    else Right(ResearchBoardState(roster, topicId + 1, question.trim, deliverable.trim, ResearchPhase.Positions))

  /** Nộp ý kiến cho giai đoạn thảo luận hiện tại; đủ người thì sang giai đoạn sau. */
  def contribute(member: String, content: String): Either[String, ResearchBoardState] =
    if !phase.isDiscussion then Left(s"Phase is '${phase.wire}': there is nothing to post with post_contribution now.")
    else if !roster.expected(phase).contains(member) then
      Left(s"$member has no part in phase '${phase.wire}' (waiting for: ${waitingFor.mkString(", ")}).")
    else if content.trim.isEmpty then Left("content is empty")
    else
      val kept = contributions.filterNot(c => c.phase == phase && c.member == member)
      Right(copy(contributions = kept :+ Contribution(member, phase, content.trim)).advanced)

  /** Kỹ sư nộp bản sản phẩm mới; bảng sang giai đoạn ký duyệt. */
  def submitArtifact(member: String, content: String, changes: String): Either[String, ResearchBoardState] =
    if phase != ResearchPhase.Synthesis then Left(s"Phase is '${phase.wire}', not 'synthesis': it is not time to submit an artifact.")
    else if member != roster.engineer then Left(s"Only ${roster.engineer} submits artifacts.")
    else if content.trim.isEmpty then Left("content is empty")
    else Right(copy(artifacts = artifacts :+ Artifact(artifacts.size + 1, content.trim, changes.trim), phase = ResearchPhase.SignOff))

  /** Ký bản sản phẩm mới nhất; đủ chữ ký thì về `synthesis` (có OBJECT) hoặc `done` (tất cả APPROVE). */
  def signOff(s: SignOff): Either[String, ResearchBoardState] =
    if phase != ResearchPhase.SignOff then Left(s"Phase is '${phase.wire}', not 'signoff': there is nothing to sign.")
    else if !roster.expected(phase).contains(s.member) then Left(s"${s.member} does not sign artifacts.")
    else
      val a = latest.get.withSignOff(s)
      Right(copy(artifacts = artifacts.init :+ a).advanced)

  private def advanced: ResearchBoardState =
    if waitingFor.nonEmpty then this
    else phase match
      case ResearchPhase.Positions => copy(phase = ResearchPhase.Critique)
      case ResearchPhase.Critique  => copy(phase = ResearchPhase.Rebuttal)
      case ResearchPhase.Rebuttal  => copy(phase = ResearchPhase.Synthesis)
      case ResearchPhase.SignOff =>
        val approved = latest.exists(_.signOffs.values.forall(_.verdict == SignOffVerdict.Approve))
        copy(phase = if approved then ResearchPhase.Done else ResearchPhase.Synthesis)
      case _ => this
