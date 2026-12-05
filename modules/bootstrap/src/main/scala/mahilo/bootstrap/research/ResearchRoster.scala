package mahilo.bootstrap.research

/** Ai ngồi ghế nào trong hội đồng (chỉ tên), để [[ResearchBoardState]] biết chờ ai ở mỗi giai đoạn.
  *
  * @param disciplines chuyên gia các ngành: nêu quan điểm, phản hồi phản biện, ký duyệt
  * @param skeptic     người phản biện: phản biện, ký duyệt
  * @param engineer    kỹ sư: viết bản sản phẩm
  */
final case class ResearchRoster(disciplines: List[String], skeptic: String, engineer: String):

  /** Ai phải nộp ở giai đoạn này. */
  def expected(phase: ResearchPhase): List[String] = phase match
    case ResearchPhase.Positions | ResearchPhase.Rebuttal => disciplines
    case ResearchPhase.Critique                           => List(skeptic)
    case ResearchPhase.Synthesis                          => List(engineer)
    case ResearchPhase.SignOff                            => disciplines :+ skeptic
    case ResearchPhase.Idle | ResearchPhase.Done          => Nil

  def all: List[String] = disciplines ++ List(skeptic, engineer)
