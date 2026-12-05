package mahilo.bootstrap.research

/** Một phiên bản sản phẩm kỹ sư nộp (hồ sơ "lý thuyết → sản phẩm") cùng chữ ký của hội đồng.
  *
  * @param version  số phiên bản trong đề tài hiện tại, bắt đầu từ 1
  * @param changes  kỹ sư tóm tắt đã sửa gì so với bản trước
  * @param signOffs chữ ký theo tên thành viên; ký lại thì bản sau đè bản trước
  */
final case class Artifact(version: Int, content: String, changes: String, signOffs: Map[String, SignOff] = Map.empty):
  def withSignOff(s: SignOff): Artifact = copy(signOffs = signOffs.updated(s.member, s))
