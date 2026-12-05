package mahilo.adapters.http

import cats.effect.IO
import org.http4s.*
import org.http4s.dsl.io.*
import org.http4s.headers.Location
import org.http4s.implicits.*

/** Giao diện web để chat với các agent ngay trên trình duyệt, thay cho việc mở mỗi agent
  * một terminal chạy CLI. Chỉ là file tĩnh (HTML/CSS/JS thuần, không build) nằm trong
  * `resources/mahilo-ui/`; trình duyệt tự nối WebSocket `/ws/{agent}` và gọi REST như mọi client khác.
  *
  *   GET /        → chuyển sang /ui/
  *   GET /ui/     → index.html
  *   GET /ui/x.js → file tĩnh
  */
object WebUiRoutes:

  private val Folder = "/mahilo-ui"

  /** Chỉ cho phép tên file đơn giản, không có "..", để không đọc được resource khác. */
  private val SafeName = "[A-Za-z0-9_-]+\\.[a-z0-9]+".r

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root =>
      IO.pure(Response[IO](Status.Found).putHeaders(Location(uri"/ui/")))
    case GET -> Root / "ui" =>
      IO.pure(Response[IO](Status.Found).putHeaders(Location(uri"/ui/")))
    case req @ GET -> Root / "ui" / file =>
      val name = if file.isEmpty then "index.html" else file
      if !SafeName.matches(name) then NotFound()
      else StaticFile.fromResource(s"$Folder/$name", Some(req)).getOrElseF(NotFound())
  }
