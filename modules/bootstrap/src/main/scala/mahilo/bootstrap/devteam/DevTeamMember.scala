package mahilo.bootstrap.devteam

import mahilo.domain.AgentName

/** Một thành viên dev team.
  *
  * @param focus   reviewer này soi gì (đưa vào prompt và hiện trên giao diện)
  * @param persona ngoài đời người này hay dùng AI nào: chỉ để hiển thị khi chạy LLM giả lập
  * @param llmVar  biến môi trường chọn LLM riêng cho thành viên này, dạng `provider[:model]`
  *                (vd `gemini`, `openai:gpt-4o-mini`, `ollama:qwen2.5:3b`); bỏ trống = dùng `MAHILO_LLM`
  */
final case class DevTeamMember(name: AgentName, title: String, focus: String, persona: String, llmVar: String)
