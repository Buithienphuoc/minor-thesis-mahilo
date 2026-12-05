package mahilo.bootstrap.settings

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import cats.effect.IO
import org.http4s.Request
import org.http4s.headers.{Authorization, Host, Origin}
import org.http4s.{AuthScheme, Credentials}

/** Ai được ĐỔI cấu hình (PUT /api/settings, POST /api/settings/restart).
  *
  * Server lắng nghe trên 0.0.0.0, nên nếu không chặn thì ai vào được cổng cũng đổi được
  * `MAHILO_LLM_BASE_URL` sang máy của họ và nhận luôn API key thật trong header `Authorization`.
  *
  *  - Gọi từ chính máy chạy server (loopback) VÀ header `Host` là tên loopback (`localhost`, `127.x.x.x`,
  *    `[::1]`) thì được. Kiểm tra `Host` để chặn DNS rebinding: trang `http://rebind.attacker.com:8000`
  *    trỏ tên miền về 127.0.0.1 thì Origin vẫn khớp Host, nhưng Host không phải tên loopback.
  *  - Gọi từ máy khác chỉ được khi đặt `MAHILO_ADMIN_TOKEN` và gửi `Authorization: Bearer <token>`.
  *  - Nếu có header `Origin` (trình duyệt), nó phải trùng `Host`: trang web lạ mở trên máy bạn
  *    không gửi lệnh đổi cấu hình tới localhost được (CSRF).
  *
  * Đọc cấu hình (GET) không cần quyền: API key đã bị che.
  */
object SettingsAccess:

  /** `None` = được phép; `Some(lý do)` = từ chối. */
  def check(req: Request[IO], adminToken: Option[String]): Option[String] =
    if !sameOrigin(req) then Some("Yêu cầu đến từ trang web khác (Origin không khớp Host), bị từ chối.")
    else if isTrustedLoopback(req) || adminToken.exists(t => bearer(req).exists(matches(_, t))) then None
    else if adminToken.isEmpty then
      Some("Chỉ đổi được cấu hình từ chính máy chạy server. Muốn đổi từ máy khác, đặt MAHILO_ADMIN_TOKEN và gửi Authorization: Bearer <token>.")
    else Some("Thiếu hoặc sai MAHILO_ADMIN_TOKEN (Authorization: Bearer <token>).")

  private def isTrustedLoopback(req: Request[IO]): Boolean =
    req.remote.exists(_.host.isLoopback) && req.headers.get[Host].exists(h => isLoopbackName(h.host))

  private def isLoopbackName(host: String): Boolean =
    val h = host.toLowerCase.stripPrefix("[").stripSuffix("]")
    h == "localhost" || h == "::1" || com.comcast.ip4s.Ipv4Address.fromString(h).exists(_.isLoopback)

  private def sameOrigin(req: Request[IO]): Boolean =
    req.headers.get[Origin] match
      case None              => true // không phải trình duyệt (curl, test...)
      case Some(Origin.Null) => false
      case Some(Origin.HostList(hosts)) =>
        req.headers.get[Host].exists { h =>
          hosts.forall { o =>
            val port = defaultPort(o.scheme.value)
            o.host.value.equalsIgnoreCase(h.host) && o.port.getOrElse(port) == h.port.getOrElse(port)
          }
        }

  private def defaultPort(scheme: String): Int = if scheme == "https" then 443 else 80

  private def bearer(req: Request[IO]): Option[String] =
    req.headers.get[Authorization].collect { case Authorization(Credentials.Token(AuthScheme.Bearer, t)) => t }

  /** So sánh thời gian hằng, để không đoán được token qua thời gian trả lời. */
  private def matches(sent: String, expected: String): Boolean =
    MessageDigest.isEqual(sent.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))
