package mahilo.bootstrap.research

import mahilo.domain.AgentName

/** Một thành viên hội đồng nghiên cứu.
  *
  * @param title   chức danh tiếng Việt (hiện trên giao diện)
  * @param lens    người này nhìn vấn đề từ góc nào (đưa vào prompt, tiếng Anh)
  * @param persona khi chạy LLM giả lập, nhãn hiện trên tab (vd "vai nhà vật lý")
  * @param llmVar  biến môi trường chọn LLM riêng, dạng `provider[:model]`; bỏ trống = dùng `MAHILO_LLM`
  */
final case class ResearchMember(name: AgentName, title: String, lens: String, persona: String, llmVar: String)
