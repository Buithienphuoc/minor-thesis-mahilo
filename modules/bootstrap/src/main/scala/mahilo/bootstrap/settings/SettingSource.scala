package mahilo.bootstrap.settings

/** Giá trị đang dùng lấy từ đâu. Thứ tự ưu tiên từ cao xuống thấp đúng như thứ tự khai báo. */
enum SettingSource(val wire: String):
  /** Chọn trên trang Settings của giao diện web (lưu trong `.env.local`). */
  case Ui extends SettingSource("ui")
  /** Biến môi trường thật của tiến trình. */
  case Environment extends SettingSource("env")
  /** File `.env` của dự án: cấu hình mặc định. */
  case DotEnvFile extends SettingSource("dotenv")
  /** Không ai đặt: dùng mặc định trong code. */
  case Default extends SettingSource("default")
