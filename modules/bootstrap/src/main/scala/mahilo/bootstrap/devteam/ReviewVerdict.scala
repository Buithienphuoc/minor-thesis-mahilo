package mahilo.bootstrap.devteam

/** Kết luận của một reviewer cho một phiên bản code, giống nút "Approve" / "Request changes" trên GitHub. */
enum ReviewVerdict(val wire: String):
  case Approve        extends ReviewVerdict("APPROVE")
  case RequestChanges extends ReviewVerdict("REQUEST_CHANGES")

object ReviewVerdict:
  /** Đọc chữ LLM gửi lên, chấp nhận vài cách viết hay gặp ("approve", "approved", "request changes", "changes"). */
  def parse(text: String): Option[ReviewVerdict] =
    text.trim.toUpperCase.replace(' ', '_').replace('-', '_') match
      case "APPROVE" | "APPROVED" | "LGTM"                              => Some(Approve)
      case "REQUEST_CHANGES" | "CHANGES_REQUESTED" | "CHANGES" | "REJECT" => Some(RequestChanges)
      case _                                                            => None
