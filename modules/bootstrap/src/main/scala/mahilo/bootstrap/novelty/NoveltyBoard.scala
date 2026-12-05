package mahilo.bootstrap.novelty

import cats.effect.{IO, Ref}
import mahilo.bootstrap.research.SignOff

/** Bảng dùng chung của hội đồng thẩm định tính mới. Tin nhắn vẫn đi qua Mahilo (`chat_with_agent`);
  * bảng giữ phần có cấu trúc và quyết định khi nào sang giai đoạn sau.
  */
final class NoveltyBoard private (ref: Ref[IO, NoveltyState]):

  def get: IO[NoveltyState] = ref.get

  def open(question: String): IO[Either[String, NoveltyState]] = update(_.open(question))

  def contribute(member: String, content: String): IO[Either[String, NoveltyState]] = update(_.contribute(member, content))

  def submitDossier(member: String, content: String, changes: String): IO[Either[String, NoveltyState]] =
    update(_.submitDossier(member, content, changes))

  def signOff(s: SignOff): IO[Either[String, NoveltyState]] = update(_.signOff(s))

  private def update(f: NoveltyState => Either[String, NoveltyState]): IO[Either[String, NoveltyState]] =
    ref.modify(st => f(st).fold(err => (st, Left(err)), next => (next, Right(next))))

object NoveltyBoard:
  def make(roster: NoveltyRoster): IO[NoveltyBoard] = Ref.of[IO, NoveltyState](NoveltyState(roster)).map(NoveltyBoard(_))
