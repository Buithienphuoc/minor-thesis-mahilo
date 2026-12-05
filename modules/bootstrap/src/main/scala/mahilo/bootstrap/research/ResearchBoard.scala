package mahilo.bootstrap.research

import cats.effect.{IO, Ref}

/** Bảng dùng chung của hội đồng nghiên cứu: đề tài, ý kiến theo giai đoạn, các bản sản phẩm và chữ ký.
  *
  * Tin nhắn giữa các agent vẫn đi qua Mahilo (`chat_with_agent`); bảng giữ phần có cấu trúc mà
  * không nên nhét vào tin nhắn, và quyết định khi nào sang giai đoạn sau (điều kiện dừng nằm ở đây,
  * không nằm trong prompt). Giao diện web đọc bảng qua [[ResearchRoutes]].
  */
final class ResearchBoard private (ref: Ref[IO, ResearchBoardState]):

  def get: IO[ResearchBoardState] = ref.get

  def open(question: String, deliverable: String): IO[Either[String, ResearchBoardState]] =
    update(_.open(question, deliverable))

  def contribute(member: String, content: String): IO[Either[String, ResearchBoardState]] =
    update(_.contribute(member, content))

  def submitArtifact(member: String, content: String, changes: String): IO[Either[String, ResearchBoardState]] =
    update(_.submitArtifact(member, content, changes))

  def signOff(s: SignOff): IO[Either[String, ResearchBoardState]] = update(_.signOff(s))

  private def update(f: ResearchBoardState => Either[String, ResearchBoardState]): IO[Either[String, ResearchBoardState]] =
    ref.modify { st =>
      f(st) match
        case Left(err)   => (st, Left(err))
        case Right(next) => (next, Right(next))
    }

object ResearchBoard:
  def make(roster: ResearchRoster): IO[ResearchBoard] =
    Ref.of[IO, ResearchBoardState](ResearchBoardState(roster)).map(ResearchBoard(_))
