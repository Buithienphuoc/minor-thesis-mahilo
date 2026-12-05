package mahilo.bootstrap.devteam

import cats.effect.IO
import io.circe.Json
import io.circe.syntax.*
import org.http4s.HttpRoutes
import org.http4s.circe.*
import org.http4s.dsl.io.*

/** API cho bảng "Code review" trên giao diện web (chỉ có khi bộ agent dev team đang chạy).
  *
  *   GET /api/devteam/review → các phiên bản code, review của từng reviewer, trạng thái đợt review
  *
  * @param labels nhãn LLM của từng thành viên, vd "gemini · gemini-flash-latest"
  */
final class DevTeamRoutes(board: ReviewBoard, labels: Map[String, String]):

  private def member(m: DevTeamMember): Json = Json.obj(
    "name"  -> m.name.value.asJson,
    "title" -> m.title.asJson,
    "llm"   -> labels.getOrElse(m.name.value, m.persona).asJson
  )

  private def view(st: ReviewBoardState): Json = Json.obj(
    "review_id" -> st.reviewId.asJson,
    "status"    -> st.status.wire.asJson,
    "author"    -> member(DevTeamTemplates.author),
    "reviewers" -> Json.arr(DevTeamTemplates.reviewers.map(member)*),
    "versions"  -> Json.arr(st.submissions.map { s =>
      Json.obj(
        "version" -> s.version.asJson,
        "changes" -> s.changes.asJson,
        "code"    -> s.code.asJson,
        "reviews" -> Json.arr(st.reviewers.flatMap(s.reviews.get).map { r =>
          Json.obj("reviewer" -> r.reviewer.asJson, "verdict" -> r.verdict.wire.asJson, "comments" -> r.comments.asJson)
        }*)
      )
    }*)
  )

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "api" / "devteam" / "review" => board.get.flatMap(st => Ok(view(st)))
  }
