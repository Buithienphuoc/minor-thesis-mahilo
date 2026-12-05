package mahilo.application.port.in

import mahilo.domain.AgentName
import mahilo.domain.agent.AgentRole

final case class AgentStatus(name: AgentName, kind: String, shortDescription: String, active: Boolean, role: AgentRole = AgentRole.Expert)
