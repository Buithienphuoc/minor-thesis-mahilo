package mahilo.bootstrap.research

import cats.effect.IO
import io.circe.Json
import io.circe.syntax.*
import org.http4s.HttpRoutes
import org.http4s.circe.*
import org.http4s.dsl.io.*

/** API cho bảng "Hội đồng nghiên cứu" trên giao diện web (chỉ có khi bộ agent research đang chạy).
  *
  *   GET /api/research/board → đề tài, giai đoạn, ý kiến của từng người, các bản hồ sơ và chữ ký
  *
  * @param labels nhãn LLM của từng thành viên, vd "gemini · gemini-flash-latest"
  */
final class ResearchRoutes(board: ResearchBoard, labels: Map[String, String]):

  private def member(m: ResearchMember): Json = Json.obj(
    "name"  -> m.name.value.asJson,
    "title" -> m.title.asJson,
    "llm"   -> labels.getOrElse(m.name.value, m.persona).asJson
  )

  private val phases: List[ResearchPhase] =
    List(ResearchPhase.Positions, ResearchPhase.Critique, ResearchPhase.Rebuttal, ResearchPhase.Synthesis, ResearchPhase.SignOff, ResearchPhase.Done)

  private def view(st: ResearchBoardState): Json = Json.obj(
    "topic_id"    -> st.topicId.asJson,
    "question"    -> st.question.asJson,
    "deliverable" -> st.deliverable.asJson,
    "phase"       -> st.phase.wire.asJson,
    "phase_label" -> st.phase.label.asJson,
    "waiting_for" -> st.waitingFor.asJson,
    "phases"      -> Json.arr(phases.map(p => Json.obj("id" -> p.wire.asJson, "label" -> p.label.asJson))*),
    "pi"          -> member(ResearchTemplates.pi),
    "disciplines" -> Json.arr(ResearchTemplates.disciplines.map(member)*),
    "skeptic"     -> member(ResearchTemplates.skeptic),
    "engineer"    -> member(ResearchTemplates.engineer),
    "contributions" -> Json.arr(st.contributions.map { c =>
      Json.obj("member" -> c.member.asJson, "phase" -> c.phase.wire.asJson, "content" -> c.content.asJson)
    }*),
    "artifacts" -> Json.arr(st.artifacts.map { a =>
      Json.obj(
        "version"   -> a.version.asJson,
        "changes"   -> a.changes.asJson,
        "content"   -> a.content.asJson,
        "sign_offs" -> Json.arr(st.roster.expected(ResearchPhase.SignOff).flatMap(a.signOffs.get).map { s =>
          Json.obj("member" -> s.member.asJson, "verdict" -> s.verdict.wire.asJson, "comments" -> s.comments.asJson)
        }*)
      )
    }*)
  )

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "api" / "research" / "board" => board.get.flatMap(st => Ok(view(st)))
  }
