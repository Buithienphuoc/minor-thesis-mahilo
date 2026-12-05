package mahilo.bootstrap.research

/** Nội dung soạn sẵn cho LLM giả lập của hội đồng nghiên cứu.
  *
  * Đề tài: làm mát bức xạ thụ động ban ngày (PDRC) cho mái nhà ở khí hậu nhiệt đới ẩm. Lý thuyết đã có
  * (Raman et al., Nature 2014; Mandal et al., Science 2018; sơn BaSO₄ của Li et al., ACS AMI 2021), sản phẩm
  * thương mại có nhưng đắt và hầu như chưa có dữ liệu đo ở khí hậu như TP.HCM.
  *
  * Kịch bản tranh luận: 4 ngành nêu quan điểm → Skeptic chỉ ra 5 lỗ hổng → 4 ngành sửa luận điểm →
  * Engineer viết hồ sơ v1 → Chemist và Skeptic OBJECT (thiếu phép đo phổ phản xạ; tiêu chí chưa khoá trước)
  * → hồ sơ v2 → cả hội đồng APPROVE.
  */
object ResearchScript:

  /** Tin người dùng gõ cho PI trong demo (và trong test). */
  val request: String =
    "Hội đồng xem giúp: làm mát bức xạ thụ động ban ngày cho mái nhà ở TP.HCM có làm thành sản phẩm được không?"

  val question: String =
    "Làm mát bức xạ thụ động ban ngày (PDRC) bằng sơn BaSO₄ có giảm được nhiệt mái nhà ở khí hậu nhiệt đới ẩm như TP.HCM không, và giảm bao nhiêu?"

  val deliverable: String =
    "Bộ kit thử nghiệm PDRC-VN: công thức sơn, hộp đo đối chứng, cảm biến + firmware, kế hoạch đo 12 tuần với tiêu chí thành công khoá trước."

  // ---------------- Giai đoạn 1: quan điểm độc lập ----------------

  private val positions: Map[String, String] = Map(
    "Physicist" ->
      """Cân bằng công suất trên mái: P_net = P_rad(T) − P_atm(T_amb) − P_sun − P_cond+conv.
        |- Mái ε≈0,95 ở 30°C bức xạ ≈ 0,95·σT⁴ ≈ 454 W/m².
        |- Bầu trời ẩm (điểm sương 25°C) có ε_sky ≈ 0,90 (mô hình Berdahl–Martin), trả lại ≈ 408 W/m² → còn ≈ 45 W/m² trước khi tính nắng.
        |- Nắng trưa ≈ 900 W/m²: phản xạ R = 0,95 hấp thụ 45 W/m² (hết sạch phần dư); R = 0,98 hấp thụ 18 W/m² → còn ≈ 27 W/m².
        |Giả định: trời quang, chắn gió đối lưu. Dự đoán kiểm chứng được: giữa trưa chỉ xuống dưới nhiệt độ không khí khi R ≥ 0,97;
        |ban đêm trời quang làm lạnh 30–50 W/m². Độ tin cậy: trung bình (ε_sky ở nhiệt đới chưa được đo kỹ).""".stripMargin,
    "Chemist" ->
      """Vật liệu: sơn BaSO₄ nồng độ cao (≈60% thể tích) trong chất kết dính acrylic, theo Li et al. 2021: R ≈ 0,98, ε ≈ 0,95 ở độ dày ~400 µm.
        |- BaSO₄ có vùng cấm rộng (~6 eV) nên không hấp thụ UV như TiO₂ (~3,2 eV), hạt phân bố cỡ rộng quanh 400 nm tán xạ tốt cả dải mặt trời.
        |- Liên kết C–O và S–O phát xạ mạnh trong cửa sổ 8–13 µm.
        |- BaSO₄ không tan, độc tính thấp (khác muối bari tan); cần khẩu trang khi trộn bột. Nguyên liệu barit công nghiệp rẻ, có sẵn.
        |Giả định: mẫu sạch. Dự đoán: R ≥ 0,96 với lớp 400–500 µm tự pha. Độ tin cậy: cao cho mẫu mới, thấp cho độ bền ngoài trời.""".stripMargin,
    "Astronomer" ->
      """Đây là bài toán "cửa sổ khí quyển" mà đài thiên văn hồng ngoại gặp hằng ngày.
        |- Cửa sổ 8–13 µm hẹp lại khi lượng hơi nước có thể kết tủa (PWV) tăng: TP.HCM ~40–60 mm, sa mạc < 10 mm, Mauna Kea ~1–2 mm.
        |- Đại lượng quyết định là chênh lệch T_amb − T_sky, đo được bằng cảm biến hồng ngoại nhìn thiên đỉnh, đúng như cảm biến mây
        |  của các đài quan sát nghiệp dư.
        |- Dữ liệu công khai dùng được: PWV và mây từ tái phân tích ERA5, mặt nạ mây 10 phút của vệ tinh Himawari-9 phủ Việt Nam.
        |Dự đoán: trời quang ở TP.HCM T_amb − T_sky ≈ 10–20 K (sa mạc 30–40 K); năng lượng làm lạnh theo ngày tương quan với T_amb − T_sky
        |chặt hơn với độ ẩm.""".stripMargin,
    "ComputerScientist" ->
      """Đề xuất "bản sao số" biến số đo thành con số tiết kiệm điện, phần cứng đo dưới 1,5 triệu đồng.
        |- Mô hình cân bằng nhiệt 1 chiều theo giờ, đầu vào thời tiết từ Open-Meteo (nhiệt độ, điểm sương, mây, bức xạ ngắn sóng).
        |- Bộ ghi: ESP32 + DS18B20 trên mặt mẫu và trong hộp + SHT31 (ẩm) + cảm biến hồng ngoại nhìn trời; ghi 1 phút/lần vào thẻ SD và MQTT.
        |- Bức xạ mặt trời: dùng dòng ngắn mạch của một tấm pin nhỏ làm đại lượng thay thế, hiệu chuẩn với trạm gần nhất.
        |- Tính tiết kiệm điện điều hoà từ chênh nhiệt mặt mái bằng mô hình truyền nhiệt qua mái đơn giản.
        |Dự đoán: sau 2 tuần hiệu chuẩn, mô hình đoán nhiệt độ mặt mẫu với RMSE ≤ 1,5°C. Chi phí điện tử < 1,5 triệu đồng.""".stripMargin
  )

  def position(member: String): String = positions.getOrElse(member, s"$member chưa có quan điểm soạn sẵn.")

  // ---------------- Giai đoạn 2: phản biện ----------------

  val critique: String =
    """1. Physicist: phép tính giả định trời quang. Mùa mưa TP.HCM mây trung bình > 70%, phần lớn ngày P_net gần 0. Phải tách luận điểm theo trời quang / có mây.
      |2. Chemist: 60% thể tích BaSO₄ vượt nồng độ thể tích bột màu tới hạn (CPVC), màng xốp nên bám bụi. R = 0,98 là đo mẫu mới trong lab;
      |   bám bẩn làm R giảm 3–5 điểm trong vài tháng = hấp thụ thêm 30–45 W/m², xoá sạch biên 27 W/m² của Physicist. Chưa có dữ liệu lão hoá.
      |3. Astronomer: cảm biến MLX90614 loại phổ thông có góc nhìn ~90°, đo cả nóc nhà và cây quanh đó, không phải thiên đỉnh. Chưa nói hiệu chuẩn thế nào.
      |4. ComputerScientist: mô hình Berdahl–Martin khớp từ số liệu các bang ở Mỹ, chưa kiểm ở nhiệt đới ẩm. RMSE ≤ 1,5°C chưa có tập dữ liệu giữ riêng để kiểm.
      |5. Chung: so với cái gì? "Mát hơn mái tôn" là hiển nhiên; phải so với sơn trắng thương mại. Prior art: màng 3M, SkyCool, sơn Purdue đã bán.
      |   Điểm mới phải là: rẻ, pha được tại chỗ, và có dữ liệu nhiệt đới. Chưa có tiêu chí thành công khoá trước thì kết quả nào cũng "thành công".""".stripMargin

  // ---------------- Giai đoạn 3: phản hồi ----------------

  private val rebuttals: Map[String, String] = Map(
    "Physicist" ->
      """Đồng ý điểm 1 và 5. Tách hai giả thuyết:
        |- H_a (khoa học): xuống dưới nhiệt độ không khí chỉ khi trời quang mùa khô, giữa trưa; ban đêm trời quang 30–50 W/m².
        |- H_b (sản phẩm): trung vị mọi thời tiết lúc 12–14h, mặt sơn BaSO₄ mát hơn mái tôn trần ≥ 15°C và mát hơn sơn trắng thương mại ≥ 3°C.
        |H_b mới là giá trị cho người dùng: giảm nhiệt mái, giảm tải điều hoà, kể cả khi không xuống dưới nhiệt độ không khí.""".stripMargin,
    "Chemist" ->
      """Đồng ý điểm 2: đo lão hoá là bắt buộc. Thử hai công thức song song:
        |- A: 60% thể tích BaSO₄ / acrylic (như Li 2021).
        |- B: 50% thể tích BaSO₄ + lớp phủ kỵ nước mỏng (gốc silicone), dưới CPVC nên màng kín hơn, ít bám bụi.
        |Đo R ở tuần 0, 6, 12, trước và sau khi rửa nước, để tách mất mát do bụi (rửa được) với do lão hoá UV (không rửa được).""".stripMargin,
    "Astronomer" ->
      """Đồng ý điểm 3: dùng MLX90614ESF-DCI (góc nhìn 5°) đặt trong ống che nắng, chĩa thiên đỉnh.
        |Hiệu chuẩn: mỗi 2 tuần đặt một tấm nhôm sơn đen ngâm nước đá (0°C) trước cảm biến.
        |Phân loại trời quang / có mây mỗi 10 phút bằng mặt nạ mây Himawari-9, đối chiếu với T_amb − T_sky đo tại chỗ.""".stripMargin,
    "ComputerScientist" ->
      """Đồng ý điểm 4: 4 tuần đầu để khớp lại hệ số mô hình bầu trời cho TP.HCM, tuần 5–12 giữ riêng để kiểm, không chỉnh mô hình.
        |Báo cáo phân bố tiết kiệm theo ngày (trung vị, P10, P90) thay vì một con số.
        |Script phân tích commit vào git trước khi bắt đầu đo, để không chỉnh phân tích theo kết quả.""".stripMargin
  )

  def rebuttal(member: String): String = rebuttals.getOrElse(member, s"$member không có phản hồi soạn sẵn.")

  /** Đóng góp cho giai đoạn đang chạy. */
  def contribution(member: String, phase: ResearchPhase): String = phase match
    case ResearchPhase.Positions => position(member)
    case ResearchPhase.Critique  => critique
    case _                       => rebuttal(member)

  // ---------------- Giai đoạn 4: hồ sơ sản phẩm ----------------

  private def hypotheses(v: Int): String =
    if v == 1 then
      """- H1 (sản phẩm): mặt sơn BaSO₄ mát hơn mái tôn trần và sơn trắng thương mại một cách đáng kể lúc 12–14h.
        |- H2 (vật liệu): R của công thức B giảm ít hơn công thức A sau 12 tuần.
        |- H3 (khoa học): trời quang mùa khô, mẫu xuống dưới nhiệt độ không khí giữa trưa.""".stripMargin
    else
      """Khoá trước tuần 1 (commit `analysis/prereg.md` + script phân tích lên git):
        |- H1 (sản phẩm): trung vị mọi thời tiết 12–14h, mặt mẫu B mát hơn mái tôn trần ≥ 15°C VÀ mát hơn sơn trắng thương mại ≥ 3°C.
        |- H2 (vật liệu): sau 12 tuần (sau khi rửa), R của B giảm ≤ 2 điểm % và ít hơn A.
        |- H3 (khoa học): ≥ 50% số giờ 12–14h trời quang (theo Himawari) trong mùa khô, mẫu B dưới nhiệt độ không khí ≥ 1°C.
        |- Thất bại nếu: H1 không đạt ngưỡng → dừng hướng sản phẩm mái, chỉ giữ làm lạnh ban đêm.""".stripMargin

  private def bom(v: Int): String =
    val common =
      """| Hạng mục | SL | Ước tính |
        ||---|---|---|
        || Bột BaSO₄ (barit công nghiệp, mịn) | 5 kg | 400.000 đ |
        || Acrylic gốc nước + phụ gia phân tán | 3 L | 350.000 đ |
        || Phủ kỵ nước gốc silicone | 0,5 L | 250.000 đ |
        || Sơn trắng mái thương mại (đối chứng) | 1 L | 200.000 đ |
        || Hộp xốp EPS + màng PE chắn gió + tôn mẫu 30×30 cm |""".stripMargin
    val boxes = if v == 1 then " 3 bộ | 450.000 đ |" else " 4 bộ | 600.000 đ |"
    val electronics =
      """|| ESP32 + thẻ SD + nguồn 5 V | 1 | 250.000 đ |
         || DS18B20 chống nước | 10 | 300.000 đ |
         || SHT31 (nhiệt, ẩm) trong lều chắn nắng | 1 | 120.000 đ |
         || MLX90614ESF-DCI (5°) + ống che | 1 | 650.000 đ |
         || Pin mặt trời nhỏ làm cảm biến bức xạ | 1 | 80.000 đ |""".stripMargin
    val spectral =
      if v == 1 then ""
      else "\n| Đo phổ phản xạ UV-Vis-NIR có cầu tích phân (0,3–2,5 µm), phòng thí nghiệm trường ĐH, 4 mẫu × 3 lần | 12 lần đo | 2.400.000 đ |"
    val total = if v == 1 then "Tổng ≈ 3,05 triệu đồng." else "Tổng ≈ 5,6 triệu đồng."
    s"$common$boxes\n$electronics$spectral\n$total"

  private def rig(v: Int): String =
    val samples =
      if v == 1 then "3 hộp đặt cạnh nhau trên sân thượng: (1) sơn BaSO₄ công thức B, (2) sơn trắng thương mại, (3) tôn trần."
      else
        "4 hộp đặt cạnh nhau trên sân thượng: (1) sơn BaSO₄ công thức B, (2) bản lặp của (1) để đo sai số giữa các hộp,\n" +
          "(3) sơn trắng thương mại, (4) tôn trần. Đổi vị trí các hộp mỗi 2 tuần để khử ảnh hưởng của chỗ đặt."
    s"""$samples
       |Mỗi hộp: xốp EPS dày 5 cm, mẫu tôn 30×30 cm làm nắp, màng PE mỏng phía trên chắn gió (trong suốt ở 8–13 µm).
       |Công thức A được sơn thêm trên tấm tôn riêng, chỉ để đo R và lão hoá.""".stripMargin

  private def plan(v: Int): String =
    val measure =
      if v == 1 then "Đo R bằng mắt thường so với giấy trắng chuẩn ở tuần 0, 6, 12."
      else "Đo phổ R (0,3–2,5 µm) tại phòng thí nghiệm ở tuần 0, 6, 12, trước và sau khi rửa; R mặt trời tính theo phổ AM1.5."
    s"""- Tuần 0: pha 2 công thức, sơn mẫu, lắp hộp, chạy thử bộ ghi 3 ngày. $measure
       |- Tuần 1–4: đo liên tục; khớp lại hệ số mô hình bầu trời cho TP.HCM.
       |- Tuần 5–12: đo liên tục; mô hình giữ nguyên, chỉ dùng để kiểm (tập giữ riêng).
       |- Tuần 6, 12: rửa mẫu, đo lại R; hiệu chuẩn cảm biến hồng ngoại bằng tấm đen 0°C mỗi 2 tuần.
       |- Tuần 13: chạy script phân tích đã commit, viết báo cáo H1–H3.""".stripMargin

  private def software(v: Int): String =
    val prereg = if v == 1 then "" else "\n- `analysis/prereg.md` + `analysis/run.py`: commit trước tuần 1; báo cáo sinh tự động từ dữ liệu thô."
    s"""- Firmware ESP32: đọc cảm biến mỗi 1 phút, ghi CSV lên thẻ SD, gửi MQTT khi có Wi-Fi.
       |- Bản sao số: mô hình cân bằng nhiệt theo giờ, thời tiết từ Open-Meteo, mặt nạ mây Himawari-9, ε_sky khớp lại cho TP.HCM.
       |- Bảng điều khiển: nhiệt độ từng hộp, T_amb − T_sky, phân bố chênh nhiệt theo ngày (trung vị, P10, P90).$prereg""".stripMargin

  private def risks(v: Int): String =
    val extra =
      if v == 1 then ""
      else "\n- Sai khác giữa các hộp lớn hơn hiệu ứng cần đo → hộp lặp (2) đo sai số; H1 chỉ tính khi chênh lệch > 3 lần sai số đó."
    s"""- Mây mùa mưa làm H3 không đo được → H3 chỉ tính mùa khô; H1 tính mọi thời tiết.
       |- Bám bụi, lão hoá UV → công thức B + phủ kỵ nước; tách mất mát do bụi và do UV bằng phép rửa.
       |- Cảm biến hồng ngoại lệch → hiệu chuẩn 2 tuần/lần, góc nhìn 5°.
       |- Prior art (3M, SkyCool, sơn Purdue) → điểm khác: chi phí < 150.000 đ/m² khi mua bột số lượng lớn, pha tại chỗ, dữ liệu nhiệt đới công khai.$extra""".stripMargin

  def artifact(v: Int): String =
    s"""# Hồ sơ PDRC-VN v$v: sơn làm mát bức xạ cho mái nhà nhiệt đới
       |
       |## 1. Mục tiêu sản phẩm và người dùng
       |Sơn mái pha được tại chỗ, chi phí < 150.000 đ/m² khi mua bột số lượng lớn, giảm nhiệt mái tôn nhà dân và nhà xưởng ở TP.HCM.
       |Người dùng: chủ nhà mái tôn, nhà xưởng nhỏ, trường học không có điều hoà.
       |
       |## 2. Giả thuyết kiểm chứng được
       |${hypotheses(v)}
       |
       |## 3. Thiết kế mẫu thử
       |${rig(v)}
       |
       |## 4. Danh mục vật tư và chi phí
       |${bom(v)}
       |
       |## 5. Kế hoạch thí nghiệm
       |${plan(v)}
       |
       |## 6. Phần mềm và dữ liệu
       |${software(v)}
       |
       |## 7. Rủi ro và cách giảm
       |${risks(v)}
       |
       |## 8. Mức sẵn sàng công nghệ
       |Hiện tại TRL 3 (đã chứng minh trong lab, ở khí hậu khô). Mục tiêu sau 12 tuần: TRL 5 (kiểm chứng trong môi trường thật ở nhiệt đới ẩm).""".stripMargin

  def changes(v: Int): String =
    if v == 1 then "Bản đầu: tổng hợp quan điểm và phản hồi sau phản biện."
    else "Thêm đo phổ phản xạ ở phòng thí nghiệm; khoá ngưỡng số cho H1–H3 và commit script trước khi đo; thêm hộp lặp để đo sai số, đổi chỗ hộp mỗi 2 tuần."

  // ---------------- Giai đoạn 5: ký duyệt ----------------

  def signOff(member: String, v: Int): SignOff =
    import SignOffVerdict.*
    (member, v) match
      case ("Chemist", 1) =>
        SignOff(member, Objection,
          """Không có phép đo phản xạ phổ: "so với giấy trắng bằng mắt" không phân biệt được R = 0,95 với 0,98, mà chênh 3 điểm là 27 W/m².
            |Không đo được R thì H2 không kiểm được. Sửa: đo UV-Vis-NIR có cầu tích phân (0,3–2,5 µm) ở phòng thí nghiệm trường ĐH, tuần 0/6/12.""".stripMargin)
      case ("Skeptic", 1) =>
        SignOff(member, Objection,
          """H1 viết "mát hơn đáng kể": chưa có ngưỡng số, kết quả nào cũng gọi là đạt được.
            |Sửa: ghi ngưỡng cho H1–H3 và điều kiện thất bại, commit cùng script phân tích trước tuần 1.
            |Chỉ có một hộp mỗi loại: không biết sai khác giữa hai hộp giống nhau là bao nhiêu. Thêm một hộp lặp và đổi chỗ định kỳ.""".stripMargin)
      case ("Physicist", 1) => SignOff(member, Approve, "Cân bằng năng lượng hợp lý. Gợi ý: ghi lại tốc độ gió để ước lượng hệ số đối lưu.")
      case ("Astronomer", 1) => SignOff(member, Approve, "Cảm biến 5° và hiệu chuẩn bằng tấm đen 0°C là đủ cho mục đích này.")
      case ("ComputerScientist", 1) => SignOff(member, Approve, "Tách tập khớp / tập kiểm rõ ràng. Gợi ý: lưu dữ liệu thô bất biến, chỉ thêm, không sửa.")
      case ("Chemist", _) => SignOff(member, Approve, "Đo phổ tuần 0/6/12, trước và sau rửa: đủ để kiểm H2.")
      case ("Skeptic", _) => SignOff(member, Approve, "Ngưỡng và điều kiện thất bại đã khoá trước; có hộp lặp đo sai số. Đồng ý.")
      case (_, _) => SignOff(member, Approve, "Bản sửa không ảnh hưởng phần của tôi. Đồng ý.")

  /** Câu ngắn chuyên gia nhắn PI sau khi nộp (dòng đầu của nội dung). */
  def brief(text: String): String =
    val first = text.linesIterator.map(_.trim).find(_.nonEmpty).getOrElse("")
    if first.length > 180 then first.take(177) + "..." else first

  def doneMessage(v: Int): String =
    s"""Hội đồng đã duyệt hồ sơ PDRC-VN v$v (cả 5 thành viên APPROVE).
       |Tranh luận đã đổi kết luận: không hứa "mái lạnh hơn không khí" (chỉ đúng khi trời quang mùa khô), mà hứa mái mát hơn tôn trần ≥ 15°C
       |và hơn sơn trắng thương mại ≥ 3°C, có ngưỡng khoá trước. v2 thêm đo phổ phản xạ ở phòng thí nghiệm, hộp lặp đo sai số.
       |Chi phí ≈ 5,6 triệu đồng, 12 tuần, TRL 3 → 5. Xem hồ sơ đầy đủ ở bảng Hội đồng nghiên cứu.""".stripMargin
