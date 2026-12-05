package mahilo.bootstrap.novelty

import cats.effect.IO
import io.circe.Json
import io.circe.syntax.*
import org.http4s.HttpRoutes
import org.http4s.circe.*
import org.http4s.dsl.io.*
import org.http4s.headers.`Content-Type`
import org.http4s.{MediaType, Charset}
import mahilo.bootstrap.research.ResearchMember

/** API cho giao diện web và để xuất biên bản.
  *
  *   GET /api/research/board        → bảng theo dạng chung mà `research.js` vẽ (cột, thành viên, ý kiến, hồ sơ, chữ ký)
  *   GET /api/novelty/transcript.md → toàn bộ tranh luận và mọi bản hồ sơ, dạng Markdown
  */
final class NoveltyRoutes(board: NoveltyBoard, labels: Map[String, String]):

  private def label(m: ResearchMember) = labels.getOrElse(m.name.value, m.persona)

  private def member(m: ResearchMember, kind: String): Json =
    Json.obj("name" -> m.name.value.asJson, "title" -> m.title.asJson, "llm" -> label(m).asJson, "kind" -> kind.asJson)

  /** Các cột tranh luận: quan điểm, rồi phản biện / phản hồi từng vòng. */
  private def columns(st: NoveltyState): List[(String, String, String, List[String])] =
    val r = st.roster
    ("positions", "Q.điểm", "Quan điểm độc lập", r.panelists) ::
      (1 to r.rounds).toList.flatMap(i =>
        List((s"critique-$i", s"P.biện $i", s"Phản biện vòng $i", r.critics), (s"rebuttal-$i", s"P.hồi $i", s"Phản hồi vòng $i", r.panelists))
      )

  private def phases(st: NoveltyState): List[(String, String)] =
    columns(st).map(c => c._1 -> c._3) ++ List("synthesis" -> "Viết hồ sơ", "signoff" -> "Ký duyệt", "done" -> "Kết thúc")

  def view(st: NoveltyState): Json = Json.obj(
    "council"     -> "Hội đồng thẩm định tính mới".asJson,
    "topic_id"    -> st.inquiryId.asJson,
    "question"    -> st.question.asJson,
    "deliverable" -> "Hồ sơ bằng chứng: tuyên bố tính mới, ma trận đe doạ, đóng góp, thiết kế đánh giá, thực nghiệm còn thiếu".asJson,
    "phase"       -> st.phaseId.asJson,
    "phase_label" -> phases(st).find(_._1 == st.phaseId).fold(st.stage.label)(_._2).asJson,
    "waiting_for" -> st.waitingFor.asJson,
    "consensus"   -> st.consensus.asJson,
    "phases"      -> Json.arr(phases(st).map((id, l) => Json.obj("id" -> id.asJson, "label" -> l.asJson))*),
    "columns" -> Json.arr(columns(st).map { (id, short, title, who) =>
      Json.obj("id" -> id.asJson, "label" -> short.asJson, "title" -> title.asJson, "members" -> who.asJson)
    }*),
    "pi"       -> member(NoveltyCouncil.chair, "chair"),
    "members"  -> Json.arr((NoveltyCouncil.panelists.map(member(_, "panelist")) ++ NoveltyCouncil.critics.map(member(_, "critic")) :+ member(NoveltyCouncil.writer, "writer"))*),
    "critics"  -> NoveltyCouncil.critics.map(_.name.value).asJson,
    "signers"  -> st.roster.signers.asJson,
    "engineer" -> member(NoveltyCouncil.writer, "writer"),
    "contributions" -> Json.arr(st.entries.map { e =>
      Json.obj("member" -> e.member.asJson, "phase" -> e.column.asJson, "content" -> e.content.asJson)
    }*),
    "artifacts" -> Json.arr(st.dossiers.map { a =>
      Json.obj(
        "version" -> a.version.asJson,
        "changes" -> a.changes.asJson,
        "content" -> a.content.asJson,
        "sign_offs" -> Json.arr(st.roster.signers.flatMap(a.signOffs.get).map { s =>
          Json.obj("member" -> s.member.asJson, "verdict" -> s.verdict.wire.asJson, "comments" -> s.comments.asJson)
        }*)
      )
    }*)
  )

  /** Biên bản đầy đủ, để lưu và trích dẫn. */
  def transcript(st: NoveltyState): String =
    val who = NoveltyCouncil.members.map(m => s"| ${m.name.value} | ${m.title} | ${label(m)} |").mkString("\n")
    val debate = columns(st).flatMap { (id, _, title, _) =>
      val es = st.entries.filter(_.column == id)
      if es.isEmpty then Nil
      else s"## $title" :: es.toList.map { e =>
        val m = NoveltyCouncil.members.find(_.name.value == e.member)
        s"### ${e.member}${m.fold("")(x => s" · ${x.title}")}\n\n${e.content}"
      }
    }
    val dossiers = st.dossiers.toList.flatMap { a =>
      val signs = st.roster.signers.flatMap(a.signOffs.get).map(s => s"- **${s.member}**: ${s.verdict.wire}. ${s.comments.replace("\n", " ")}")
      List(s"## Hồ sơ v${a.version}", s"_Thay đổi: ${a.changes}_", a.content, s"### Chữ ký trên v${a.version}", signs.mkString("\n"))
    }
    (List(
      s"# Biên bản hội đồng thẩm định tính mới · cuộc thẩm định ${st.inquiryId}",
      s"**Câu hỏi:** ${st.question}",
      s"**Trạng thái:** ${st.phaseId}${if st.stage == NoveltyStage.Done then (if st.consensus then " (đồng thuận)" else " (còn bất đồng)") else ""}",
      "| Agent | Vai | LLM |\n|---|---|---|\n" + who
    ) ++ debate ++ dossiers).mkString("\n\n") + "\n"

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "api" / "research" / "board"        => board.get.flatMap(st => Ok(view(st)))
    case GET -> Root / "api" / "novelty" / "transcript.md" =>
      board.get.flatMap(st => Ok(transcript(st)).map(_.withContentType(`Content-Type`(MediaType.text.markdown, Charset.`UTF-8`))))
  }
