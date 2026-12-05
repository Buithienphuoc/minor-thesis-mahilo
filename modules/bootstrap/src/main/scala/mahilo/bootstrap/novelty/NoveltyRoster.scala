package mahilo.bootstrap.novelty

/** Ai ngồi ghế nào (chỉ tên) và luật chơi của hội đồng.
  *
  * @param panelists   chuyên gia: nêu quan điểm, phản hồi mỗi vòng phản biện, ký duyệt
  * @param critics     người phản biện (devil's advocate): phản biện mỗi vòng, ký duyệt
  * @param writer      người viết hồ sơ bằng chứng
  * @param rounds      số vòng phản biện ↔ phản hồi
  * @param maxVersions số bản hồ sơ tối đa; hết mà vẫn có OBJECT thì kết thúc và ghi nhận bất đồng
  */
final case class NoveltyRoster(panelists: List[String], critics: List[String], writer: String, rounds: Int, maxVersions: Int):
  require(rounds >= 1 && maxVersions >= 1)

  def expected(stage: NoveltyStage): List[String] = stage match
    case NoveltyStage.Positions | NoveltyStage.Rebuttal => panelists
    case NoveltyStage.Critique                          => critics
    case NoveltyStage.Synthesis                         => List(writer)
    case NoveltyStage.SignOff                           => signers
    case NoveltyStage.Idle | NoveltyStage.Done          => Nil

  def signers: List[String] = panelists ++ critics
  def all: List[String]     = panelists ++ critics :+ writer
