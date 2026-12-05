package mahilo.bootstrap.novelty

/** Gói bằng chứng mọi thành viên đọc qua `read_board`: Mahilo là gì, hai giả thuyết về tính mới (Perplexity và
  * bản tổng quan tài liệu), các công trình gần nhất đã kiểm nguồn. Nằm ở `resources/novelty/evidence-pack.md`
  * để sửa nội dung không cần build lại code. `MAHILO_NOVELTY_EVIDENCE` (đường dẫn file) đè lên bản đóng gói.
  */
object EvidencePack:
  lazy val text: String =
    sys.env.get("MAHILO_NOVELTY_EVIDENCE").map(p => scala.io.Source.fromFile(p, "UTF-8")).orElse(
      Option(getClass.getResourceAsStream("/novelty/evidence-pack.md")).map(scala.io.Source.fromInputStream(_, "UTF-8"))
    ).map(s => try s.mkString finally s.close()).getOrElse("(evidence pack missing)")
