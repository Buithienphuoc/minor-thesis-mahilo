package mahilo.bootstrap

import cats.effect.{IO, Ref}
import mahilo.application.port.out.{LlmClient, LlmReply, LlmRequest}

/** LLM giả cho test lỗi: khi `failing` là true thì ném exception giống API Anthropic báo
  * hết credit; khi false thì chuyển tiếp cho `delegate` như bình thường.
  */
final class FlakyLlmClient(failing: Ref[IO, Boolean], delegate: LlmClient) extends LlmClient:
  def complete(request: LlmRequest): IO[LlmReply] =
    failing.get.ifM(IO.raiseError(FlakyLlmClient.creditTooLow), delegate.complete(request))

object FlakyLlmClient:
  val message = "400: Your credit balance is too low to access the Anthropic API."
  val creditTooLow: RuntimeException = RuntimeException(message)
