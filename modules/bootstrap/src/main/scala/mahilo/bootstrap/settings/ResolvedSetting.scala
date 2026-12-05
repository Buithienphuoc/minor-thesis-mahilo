package mahilo.bootstrap.settings

/** Giá trị đang dùng của một biến và nơi nó đến từ. `value` là `None` khi chưa ai đặt. */
final case class ResolvedSetting(value: Option[String], source: SettingSource)
