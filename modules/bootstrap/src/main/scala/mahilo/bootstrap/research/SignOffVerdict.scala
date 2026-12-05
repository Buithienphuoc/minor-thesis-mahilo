package mahilo.bootstrap.research

/** Kết luận khi ký duyệt bản sản phẩm. */
enum SignOffVerdict(val wire: String):
  case Approve   extends SignOffVerdict("APPROVE")
  case Objection extends SignOffVerdict("OBJECT")

object SignOffVerdict:
  /** Đọc chữ LLM gửi lên, chấp nhận vài cách viết hay gặp. */
  def parse(text: String): Option[SignOffVerdict] =
    text.trim.toUpperCase.replace(' ', '_').replace('-', '_') match
      case "APPROVE" | "APPROVED" | "ACCEPT" | "AGREE"                       => Some(Approve)
      case "OBJECT" | "OBJECTION" | "REJECT" | "REQUEST_CHANGES" | "DISAGREE" => Some(Objection)
      case _                                                                 => None
