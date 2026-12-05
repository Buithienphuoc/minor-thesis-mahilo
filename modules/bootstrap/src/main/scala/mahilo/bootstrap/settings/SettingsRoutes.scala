package mahilo.bootstrap.settings

import scala.concurrent.duration.*
import cats.effect.IO
import io.circe.Json
import io.circe.syntax.*
import org.http4s.*
import org.http4s.circe.*
import org.http4s.dsl.io.*

/** API cho trang Settings của giao diện web.
  *
  *   GET  /api/settings          các biến, giá trị đang dùng, lấy từ đâu (API key đã bị che)
  *   PUT  /api/settings          {"MAHILO_LLM": "ollama", "MAHILO_LLM_MODEL": null, ...}
  *                               chuỗi = ghi đè; null = bỏ ghi đè, quay về .env
  *   POST /api/settings/restart  khởi động lại server trong cùng tiến trình để áp dụng cấu hình mới
  *
  * Nằm ở `bootstrap` vì chỉ composition root mới biết cấu hình lắp ráp adapter ra sao.
  * API key không bao giờ được trả về nguyên văn, và không được ghi ra log. Chỉ máy chạy server
  * (hoặc ai có `MAHILO_ADMIN_TOKEN`) mới đổi được cấu hình: xem `SettingsAccess`.
  */
final class SettingsRoutes(store: SettingsStore, running: RunningSetup, restart: IO[Unit], adminToken: Option[String] = None):

  /** Chỉ chạy `action` khi người gọi được phép đổi cấu hình (xem `SettingsAccess`). */
  private def guarded(req: Request[IO])(action: IO[Response[IO]]): IO[Response[IO]] =
    SettingsAccess.check(req, adminToken).fold(action)(reason => Forbidden(Json.obj("error" -> reason.asJson)))


  private def view(ui: Map[String, String]): Json =
    Json.obj(
      "file" -> store.file.toString.asJson,
      "running" -> Json.obj(
        "example"       -> running.example.asJson,
        "llm"           -> running.llm.asJson,
        "model"         -> running.model.asJson,
        "startup_error" -> running.startupError.asJson,
        "started_at"    -> running.startedAt.asJson
      ),
      "fields" -> Json.arr(SettingsCatalog.fields.map { f =>
        val r      = store.resolve(ui, f.key)
        val secret = f.kind == SettingKind.Secret
        Json.obj(
          "key"      -> f.key.asJson,
          "label"    -> f.label.asJson,
          "group"    -> f.group.asJson,
          "kind"     -> f.kind.wire.asJson,
          "help"     -> f.help.asJson,
          "options"  -> f.options.asJson,
          "fallback" -> f.fallback.asJson,
          "value"    -> (if secret then r.value.map(SecretMask(_)) else r.value).getOrElse("").asJson,
          "is_set"   -> r.value.isDefined.asJson,
          "source"   -> r.source.wire.asJson
        )
      }*)
    )

  /** Chỉ nhận biến có trong `SettingsCatalog`; giá trị là chuỗi hoặc null. */
  private def parseChanges(body: Json): Either[String, Map[String, Option[String]]] =
    body.asObject.toRight("Body phải là một object JSON").flatMap { obj =>
      obj.toList.foldLeft[Either[String, Map[String, Option[String]]]](Right(Map.empty)) {
        case (Left(e), _) => Left(e)
        case (Right(acc), (k, v)) =>
          if SettingsCatalog.byKey(k).isEmpty then Left(s"Không chỉnh được biến '$k' từ giao diện web")
          else if v.isNull then Right(acc.updated(k, None))
          else v.asString.toRight(s"Giá trị của $k phải là chuỗi hoặc null").flatMap { s =>
            // Xuống dòng sẽ chèn thêm biến khác vào .env.local, lọt qua danh mục cho phép.
            if s.exists(_.isControl) then Left(s"Giá trị của $k không được chứa ký tự điều khiển (xuống dòng, tab...)")
            else Right(acc.updated(k, Some(s.trim)))
          }
      }
    }

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "api" / "settings" =>
      store.current.flatMap(ui => Ok(view(ui)))

    case req @ PUT -> Root / "api" / "settings" => guarded(req) {
      req.as[Json].attempt.flatMap {
        case Left(_) => BadRequest(Json.obj("error" -> "Body không phải JSON".asJson))
        case Right(body) =>
          parseChanges(body) match
            case Left(err)      => BadRequest(Json.obj("error" -> err.asJson))
            case Right(changes) => store.update(changes) *> store.current.flatMap(ui => Ok(view(ui)))
      }
    }

    case req @ POST -> Root / "api" / "settings" / "restart" => guarded(req) {
      // Trả lời trước, khởi động lại sau một nhịp để câu trả lời kịp tới trình duyệt.
      (IO.sleep(300.millis) *> restart).start *> Accepted(Json.obj("restarting" -> true.asJson))
    }
  }
