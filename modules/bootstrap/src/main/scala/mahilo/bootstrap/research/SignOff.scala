package mahilo.bootstrap.research

/** Chữ ký của một thành viên hội đồng cho một bản sản phẩm. */
final case class SignOff(member: String, verdict: SignOffVerdict, comments: String)
