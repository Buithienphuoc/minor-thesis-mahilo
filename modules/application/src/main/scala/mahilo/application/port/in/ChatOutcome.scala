package mahilo.application.port.in

import mahilo.domain.AgentName

/** Kết quả một lượt chat trực tiếp. */
enum ChatOutcome:
  case Replied(text: String, activeAgents: List[AgentName])
  case AgentNotFound(agent: AgentName)
  case AgentInactive(agent: AgentName)

  /** Lượt chat hỏng giữa chừng (vd. API LLM báo lỗi: hết credit, sai key, quá tải...).
    * Session của agent giữ nguyên như trước lượt này, nên tin nhắn sau vẫn chạy bình thường.
    */
  case Failed(agent: AgentName, error: String)
