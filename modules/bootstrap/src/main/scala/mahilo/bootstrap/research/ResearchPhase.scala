package mahilo.bootstrap.research

/** Các giai đoạn của một đề tài trên [[ResearchBoard]]. Bảng tự chuyển giai đoạn khi đủ người nộp.
  *
  * {{{
  *   idle ─open_topic─► positions ─(4 ngành nộp)─► critique ─(Skeptic nộp)─► rebuttal ─(4 ngành nộp)─►
  *   synthesis ─(Engineer nộp bản sản phẩm)─► signoff ─┬─ có OBJECT ─► synthesis (bản mới)
  *                                                      └─ tất cả APPROVE ─► done
  * }}}
  *
  * @param wire  tên trong JSON và trong câu trả lời của tool
  * @param label tên tiếng Việt cho giao diện web
  */
enum ResearchPhase(val wire: String, val label: String):
  /** Chưa có đề tài nào. */
  case Idle extends ResearchPhase("idle", "chưa mở đề tài")
  /** Mỗi chuyên gia ngành nêu quan điểm độc lập. */
  case Positions extends ResearchPhase("positions", "quan điểm")
  /** Người phản biện tìm lỗ hổng trong các quan điểm. */
  case Critique extends ResearchPhase("critique", "phản biện")
  /** Chuyên gia ngành sửa, rút lại hoặc bảo vệ luận điểm. */
  case Rebuttal extends ResearchPhase("rebuttal", "phản hồi")
  /** Kỹ sư viết (hoặc sửa) bản sản phẩm. */
  case Synthesis extends ResearchPhase("synthesis", "tổng hợp")
  /** Hội đồng ký duyệt bản sản phẩm mới nhất. */
  case SignOff extends ResearchPhase("signoff", "ký duyệt")
  /** Cả hội đồng đã approve bản sản phẩm mới nhất. */
  case Done extends ResearchPhase("done", "đã duyệt")

  /** Giai đoạn nộp ý kiến bằng `post_contribution`. */
  def isDiscussion: Boolean = this == Positions || this == Critique || this == Rebuttal
