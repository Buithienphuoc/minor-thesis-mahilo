package mahilo.bootstrap.devteam

import cats.effect.{IO, Ref}

/** "Pull request" dùng chung của dev team: tác giả đẩy code lên, reviewer đọc và để lại review.
  *
  * Tin nhắn giữa các agent vẫn đi qua Mahilo (`chat_with_agent`), bảng này chỉ giữ phần
  * không nên nhét vào tin nhắn: toàn bộ code của từng phiên bản và kết luận của từng reviewer.
  * Giao diện web đọc bảng này qua `DevTeamRoutes` để hiện ai đã approve.
  */
final class ReviewBoard private (ref: Ref[IO, ReviewBoardState]):

  def get: IO[ReviewBoardState] = ref.get

  /** @return phiên bản vừa tạo */
  def submit(code: String, changes: String): IO[Submission] =
    ref.updateAndGet(_.submit(code, changes)).map(_.latest.get)

  def review(r: Review): IO[Either[String, Submission]] =
    ref.modify { st =>
      st.review(r) match
        case Left(err)   => (st, Left(err))
        case Right(next) => (next, Right(next.latest.get))
    }

object ReviewBoard:
  def make(reviewers: List[String]): IO[ReviewBoard] =
    Ref.of[IO, ReviewBoardState](ReviewBoardState(reviewers)).map(ReviewBoard(_))
