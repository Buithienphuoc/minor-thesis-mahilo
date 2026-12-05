package mahilo.bootstrap.settings

/** Che API key trước khi trả cho trình duyệt: chỉ để lộ vài ký tự đầu và cuối, đủ để nhận ra key nào. */
object SecretMask:
  def apply(secret: String): String =
    if secret.isEmpty then ""
    else if secret.length <= 10 then "•" * 6
    else s"${secret.take(4)}…${secret.takeRight(4)}"
