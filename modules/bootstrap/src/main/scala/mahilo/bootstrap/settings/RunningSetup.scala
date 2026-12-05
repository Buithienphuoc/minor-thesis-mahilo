package mahilo.bootstrap.settings

/** Cấu hình mà lần khởi động hiện tại đang thực sự chạy, để giao diện web hiển thị.
  *
  * @param startupError khác `None` khi cấu hình đã lưu không khởi động được (vd thiếu API key):
  *                     server khi đó tạm chạy bằng LLM giả lập để bạn vẫn vào được Settings sửa lại.
  * @param startedAt    thời điểm (epoch millis) lần khởi động này bắt đầu: giao diện web nhìn giá trị
  *                     này đổi để biết server đã khởi động lại xong
  */
final case class RunningSetup(example: String, llm: String, model: String, startupError: Option[String], startedAt: Long)
