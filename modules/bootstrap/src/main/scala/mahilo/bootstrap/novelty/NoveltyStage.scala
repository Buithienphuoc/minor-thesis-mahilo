package mahilo.bootstrap.novelty

/** Giai đoạn của một cuộc thẩm định trên [[NoveltyBoard]]. Bảng tự chuyển giai đoạn khi đủ người nộp.
  *
  * {{{
  *   idle ─open_inquiry─► positions ─(mọi panelist nộp)─► critique·1 ─(mọi critic nộp)─► rebuttal·1 ─► critique·2 ─► ...
  *   rebuttal·N ─► synthesis ─(Writer nộp hồ sơ)─► signoff ─┬─ còn OBJECT và chưa hết số bản ─► synthesis (bản mới)
  *                                                         ├─ tất cả APPROVE ─► done (đồng thuận)
  *                                                         └─ hết số bản mà vẫn OBJECT ─► done (ghi nhận bất đồng)
  * }}}
  */
enum NoveltyStage(val wire: String, val label: String):
  case Idle      extends NoveltyStage("idle", "chưa mở")
  case Positions extends NoveltyStage("positions", "quan điểm")
  case Critique  extends NoveltyStage("critique", "phản biện")
  case Rebuttal  extends NoveltyStage("rebuttal", "phản hồi")
  case Synthesis extends NoveltyStage("synthesis", "viết hồ sơ")
  case SignOff   extends NoveltyStage("signoff", "ký duyệt")
  case Done      extends NoveltyStage("done", "kết thúc")

  def isDiscussion: Boolean = this == Positions || this == Critique || this == Rebuttal
  def hasRound: Boolean     = this == Critique || this == Rebuttal
