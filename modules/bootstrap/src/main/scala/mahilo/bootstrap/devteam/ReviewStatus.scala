package mahilo.bootstrap.devteam

/** Trạng thái của đợt review, nhìn từ phiên bản code mới nhất. */
enum ReviewStatus(val wire: String):
  /** Chưa có code nào được gửi. */
  case Idle extends ReviewStatus("idle")
  /** Còn reviewer chưa review bản mới nhất. */
  case InReview extends ReviewStatus("in_review")
  /** Mọi reviewer đã review, có ít nhất một người yêu cầu sửa. */
  case ChangesRequested extends ReviewStatus("changes_requested")
  /** Mọi reviewer đều approve bản mới nhất. */
  case Approved extends ReviewStatus("approved")
