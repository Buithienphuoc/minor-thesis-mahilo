package mahilo.bootstrap.devteam

/** Dữ liệu của bảng review: các phiên bản code của đợt review hiện tại.
  *
  * @param reviewers tên các reviewer phải review mỗi phiên bản
  * @param reviewId  đợt review thứ mấy (tăng khi tác giả bắt đầu lại sau khi đã được approve)
  */
final case class ReviewBoardState(reviewers: List[String], reviewId: Int = 0, submissions: Vector[Submission] = Vector.empty):

  def latest: Option[Submission] = submissions.lastOption

  def status: ReviewStatus = latest match
    case None                                                    => ReviewStatus.Idle
    case Some(s) if waitingFor(s).nonEmpty                       => ReviewStatus.InReview
    case Some(s) if s.reviews.values.forall(_.verdict == ReviewVerdict.Approve) => ReviewStatus.Approved
    case Some(_)                                                 => ReviewStatus.ChangesRequested

  def waitingFor(s: Submission): List[String] = reviewers.filterNot(s.reviews.contains)

  /** Gửi bản mới. Nếu đợt trước đã được approve hết (hoặc chưa có gì) thì mở đợt review mới từ v1. */
  def submit(code: String, changes: String): ReviewBoardState =
    if status == ReviewStatus.Approved || status == ReviewStatus.Idle then
      copy(reviewId = reviewId + 1, submissions = Vector(Submission(1, code, changes)))
    else copy(submissions = submissions :+ Submission(submissions.size + 1, code, changes))

  /** Ghi review cho bản mới nhất. */
  def review(r: Review): Either[String, ReviewBoardState] = latest match
    case None                                    => Left("Chưa có code nào để review.")
    case Some(_) if !reviewers.contains(r.reviewer) => Left(s"${r.reviewer} không phải reviewer của đợt này.")
    case Some(s)                                 => Right(copy(submissions = submissions.init :+ s.withReview(r)))
