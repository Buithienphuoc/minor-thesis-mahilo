package mahilo.domain.agent

/** Vai trò của agent trong nhóm. Bản Python không có khái niệm này; thêm vào để giao diện
  * web tô màu tab (điều phối = xanh dương, chuyên gia = xanh lá) và để người đọc code biết
  * agent nào là "cửa trước" nói chuyện với khách.
  *
  *  - Orchestrator: nhận yêu cầu từ người dùng rồi điều phối tới agent khác (vd dispatcher, SalesAgent).
  *  - Expert:       chuyên gia một mảng, thường chỉ trả lời agent khác (vd plumber, ProductAgent).
  */
enum AgentRole(val wire: String):
  case Orchestrator extends AgentRole("orchestrator")
  case Expert       extends AgentRole("expert")
