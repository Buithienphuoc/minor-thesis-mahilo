package mahilo.bootstrap

import cats.effect.IO
import org.http4s.HttpRoutes
import mahilo.application.service.AgentDefinition
import mahilo.domain.AgentName

/** Một "ví dụ" của `ServerMain` = bộ agent + agent nào bật sẵn (+ API riêng của ví dụ, nếu có). */
private[bootstrap] final case class Example(agents: List[AgentDefinition], startActive: List[AgentName], routes: HttpRoutes[IO] = HttpRoutes.empty[IO])
