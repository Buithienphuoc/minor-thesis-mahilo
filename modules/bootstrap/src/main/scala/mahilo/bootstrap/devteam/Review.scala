package mahilo.bootstrap.devteam

/** Một lượt review: ai review, kết luận gì, góp ý gì. */
final case class Review(reviewer: String, verdict: ReviewVerdict, comments: String)
