package mahilo.bootstrap.research

/** Một ý kiến nộp lên bảng: ai, ở giai đoạn nào, nội dung gì. */
final case class Contribution(member: String, phase: ResearchPhase, content: String)
