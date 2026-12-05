package mahilo.bootstrap.settings

/** Ô nhập trên trang Settings: chọn từ danh sách, gõ chữ, hay bí mật (API key, không bao giờ trả về nguyên văn). */
enum SettingKind(val wire: String):
  case Choice extends SettingKind("choice")
  case Text   extends SettingKind("text")
  case Secret extends SettingKind("secret")
