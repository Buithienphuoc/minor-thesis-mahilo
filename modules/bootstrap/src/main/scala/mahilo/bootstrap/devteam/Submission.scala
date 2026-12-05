package mahilo.bootstrap.devteam

/** Một phiên bản code tác giả gửi lên (giống một lần push lên PR) cùng các review của nó.
  *
  * @param version số phiên bản trong đợt review hiện tại, bắt đầu từ 1
  * @param changes tác giả tóm tắt đã sửa gì so với bản trước
  * @param reviews review theo tên reviewer; reviewer gửi lại thì bản sau đè bản trước
  */
final case class Submission(version: Int, code: String, changes: String, reviews: Map[String, Review] = Map.empty):
  def withReview(r: Review): Submission = copy(reviews = reviews.updated(r.reviewer, r))
