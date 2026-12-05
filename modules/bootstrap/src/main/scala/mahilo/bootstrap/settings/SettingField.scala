package mahilo.bootstrap.settings

/** Một biến cấu hình hiện trên trang Settings.
  *
  * @param key      tên biến, giống hệt trong `.env` (vd `MAHILO_LLM`)
  * @param label    nhãn hiển thị
  * @param group    nhóm trên form
  * @param options  các lựa chọn (chỉ với `SettingKind.Choice`); "" nghĩa là bỏ trống
  * @param fallback mặc định trong code khi không ai đặt, chỉ để hiển thị
  */
final case class SettingField(
    key: String,
    label: String,
    group: String,
    kind: SettingKind,
    help: String = "",
    options: List[String] = Nil,
    fallback: String = ""
)
