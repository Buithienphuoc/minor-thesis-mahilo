# Đánh giá tính mới của Mahilo: kết luận hội đồng và hướng đi tiếp

_Ghi lại ngày 06/12/2026 để sau này tra lại. Nguồn: lần chạy thật hội đồng thẩm định tính mới ngày 05/12/2026
(`MAHILO_EXAMPLE=novelty`, 13 agent chạy trên Gemini, [PR #13](https://github.com/Buithienphuoc/minor-thesis-mahilo/pull/13)).
Biên bản đầy đủ: [novelty-council/bien-ban-2026-12-05.md](novelty-council/bien-ban-2026-12-05.md), mục "Hồ sơ v3" và
"Chữ ký trên v3". Danh sách kịch bản: [scenarios.md](scenarios.md), mục 2.3b._

> **Lưu ý khi trích dẫn tài liệu này:** "chuyên gia" trong hội đồng là các model Gemini cỡ flash/lite cùng đọc một gói
> bằng chứng ([`evidence-pack.md`](../modules/bootstrap/src/main/resources/novelty/evidence-pack.md)). Kết luận dưới đây
> là kết quả rà soát lập luận, không thay cho phản biện của người thật và không phải là số liệu thực nghiệm.

## Cập nhật 06/12/2026: kiểm tra lại prior art thời LLM

**Lý do:** Phuoc phản biện rằng Electric Elves đã có từ 2002 thì chắc chắn đã có hệ thống dùng LLM làm lại ý tưởng
"mỗi người một agent, các agent tự phối hợp và tự quyết khi nào hỏi người của mình". **Phuoc đúng.** Một vòng tìm kiếm
có chủ đích (06/12/2026) tìm ra 18 công trình 2024–2026, hầu hết là preprint năm 2026. Danh sách đầy đủ, kèm việc mỗi
công trình làm và chưa làm, nằm ở mục E của
[`evidence-pack.md`](../modules/bootstrap/src/main/resources/novelty/evidence-pack.md).

### Những công trình đe doạ trực tiếp nhất

| Công trình | Đã làm | Chưa làm | Hệ quả cho Mahilo |
|---|---|---|---|
| [MPAC](https://arxiv.org/abs/2604.09744) (Qian, Fang, Li, preprint 2026) | Giao thức cho agent của **nhiều chủ thể độc lập** cùng làm việc: coordinator, khai báo ý định, xung đột có cấu trúc, tầng governance "phải luôn có đường leo thang lên người" | Chỉ 1 lần chạy benchmark với 3 agent; trọng tài trong demo leo thang là một agent Claude; không nghiên cứu **khi nào** agent nên hỏi người của nó | Kiến trúc "multi-principal + governance + leo thang" **không còn mới** |
| [GAIA](https://arxiv.org/abs/2511.06262) (Zhao, Li, preprint) | Principal / Delegate / Counterparty, ranh giới uỷ quyền, trạng thái ESCALATE có payload gửi người | Chỉ song phương; là khái niệm, chưa có số liệu | Như trên |
| [Present](https://arxiv.org/abs/2610.36435) (Pan et al., NYU/Stanford, preprint 10/2026) | Agent đàm phán thay người với agent khác, **có và không có** người dùng tương tác: có người thì payout cao hơn khoảng 13,7%, chủ yếu nhờ lần hỏi ý đầu tiên | So sánh có mặt và vắng mặt, chưa có chính sách chọn lúc nào hỏi | Gần nhất với thí nghiệm C0–C3 của Mahilo |
| [CalBench](https://arxiv.org/abs/2605.09823) (Stanford, preprint 2026) | Bản LLM của bài toán xếp lịch Electric Elves: mỗi agent giữ lịch riêng, thương lượng cuộc họp, đo rò rỉ thông tin | Không có người trong vòng lặp | Có thể dùng làm bộ kịch bản đánh giá |
| [HiL-Bench](https://arxiv.org/abs/2604.09408) (Scale AI, preprint 2026) | Đo agent có biết **khi nào hỏi** không (Ask-F1), 300 task | Một agent, một người | Đã có thước đo và benchmark cho "khi nào hỏi" |
| [Act or Escalate?](https://arxiv.org/abs/2604.08588) (Harvard/JHU, preprint 2026) | Agent chọn tự làm hay leo thang theo tỉ lệ chi phí; LLM thường quá tự tin; SFT đạt chính sách tối ưu Bayes | Một agent | Baseline "leo thang tối ưu theo chi phí" mà reviewer sẽ đòi so sánh |

Các công trình liên quan khác: [Multi-User LLM Agents](https://arxiv.org/abs/2604.08567) (một agent phục vụ nhiều người),
[How Should Your Agent Talk to Mine?](https://lacuna.tiptreesystems.com/work/how-should-your-agent-talk-to-mine-measuring-the-utilitysecurity-frontier-of/wrk_9b23adb4869d7246ffdc1f664d9c8afd)
(AIWILD @ ICML 2026, 25 agent của nhiều người trong một startup giả lập), [PrincipalBench](https://arxiv.org/abs/2606.30383),
[Language Agents as Digital Representatives](https://arxiv.org/abs/2502.09369) (DeepMind),
[Intelligent AI Delegation](https://arxiv.org/abs/2602.11865) (DeepMind, khái niệm),
[Levels of Autonomy for AI Agents](https://arxiv.org/abs/2506.12469) (khái niệm),
[Meeting Delegate](https://aclanthology.org/2025.hcinlp-1.24) (HCI+NLP @ EMNLP 2025),
[AI Delegates with a Dual Focus](https://arxiv.org/abs/2409.17642), [Magentic-UI](https://arxiv.org/abs/2507.22358),
[Ask-before-Plan](https://arxiv.org/abs/2406.12639) (Findings of EMNLP 2024),
[Managing Uncertainty in LLM-based MAS](https://arxiv.org/abs/2602.23005), và bài ACL 2026 của KAIST về
[agent đại diện bị chi phối bởi động lực xã hội](https://aclanthology.org/2026.acl-long.1756.pdf).

### Hội đồng chạy lại (06/12/2026)

Cùng 13 agent, Gemini thật, đọc evidence pack đã có mục E. Chỉ đủ quota cho **1 vòng** phản biện và **2 bản** hồ sơ:
v1 được 1 APPROVE, 10 OBJECT; v2 được **8 APPROVE, 3 OBJECT** (ReviewerTwo, PriorArtHunter, CscwResearcher).
Kết thúc **không có đồng thuận**. Biên bản: [novelty-council/bien-ban-2026-12-06.md](novelty-council/bien-ban-2026-12-06.md).

**Kết luận của hội đồng (hồ sơ v2):**

1. Kiến trúc "mỗi người một agent + đường leo thang lên người" **không còn là điểm mới** (MPAC, GAIA). Interoperability
   vẫn bị loại (MCP/A2A). "Khi nào hỏi" ở mức một agent cũng đã có (HiL-Bench, Act or Escalate).
2. Tuyên bố còn lại, hẹp hơn nhiều: **leo thang có nhận thức phối hợp** (coordination-aware selective escalation).
   Agent quyết định hỏi người của mình dựa trên cả độ chắc chắn của bản thân lẫn **chi phí mà việc hỏi (hoặc không hỏi)
   gây ra cho các agent và người khác** trong mạng lưới. Mahilo đóng vai nền tảng thí nghiệm, không phải đóng góp.
3. Baseline phải mạnh: chính sách tối ưu theo chi phí của Act or Escalate và giao thức MPAC, không chỉ "luôn hỏi" và
   "không bao giờ hỏi".
4. Bắt buộc có số liệu: nghiên cứu người dùng thật (hội đồng đề xuất tối thiểu 15–20 người) đo NASA-TLX và chi phí
   gián đoạn của cả hệ thống.

**Phản đối còn lại:** ReviewerTwo cho rằng nếu mỗi agent chỉ hỏi người của chính nó thì đó vẫn là bài toán một agent
lặp N lần, trừ khi chứng minh được việc leo thang của agent A làm thay đổi chính sách của agent B (cần mô hình toán hoặc
lý thuyết trò chơi). PriorArtHunter đòi định nghĩa "systemic interruption cost" bằng một hàm mục tiêu cụ thể.

### Đánh giá của mình sau khi kiểm tra lại

- **Tính mới còn lại có, nhưng rất hẹp và đang đóng nhanh.** Chưa tìm thấy nghiên cứu *thực nghiệm* nào đo việc nhiều
  agent của nhiều người, đang phối hợp với nhau, **mỗi agent tự chọn lúc hỏi người của mình**, so với các chính sách
  never/always/luật/tối ưu theo chi phí, trên cả chất lượng và mức làm phiền. Nhưng MPAC, Present, CalBench, HiL-Bench
  đều mới ra trong năm 2026, nên rất có thể sẽ có người làm điều này trước khi Mahilo có số liệu.
- Phản biện của ReviewerTwo là điểm then chốt: muốn khác "HiL-Bench lặp N lần", thí nghiệm phải có **sự phụ thuộc
  giữa các principal** (một câu hỏi làm chậm hoặc đổi quyết định của người khác) và đo được hiệu ứng đó.
- Hồ sơ v2 có lỗi nhỏ: xếp Act or Escalate (E7) vào điều kiện "Autonomous", trong khi E7 là chính sách tự làm *hoặc*
  leo thang theo chi phí. Mục "kiểm chứng theo EU AI Act" không có trong evidence pack.
- Cả hội đồng vẫn là các model Gemini flash/lite đọc cùng một gói bằng chứng do mình soạn, nên không thay được reviewer thật.

**Việc cần làm cập nhật:** thêm baseline E7 (tối ưu theo chi phí) và một điều kiện có phụ thuộc giữa các principal vào
kế hoạch C0–C3; cân nhắc dùng kịch bản kiểu CalBench (xếp lịch nhiều người) vì nó có đáp án tối ưu để chấm điểm.

## Tóm tắt 3 kết luận

| # | Kết luận | Hệ quả |
|---|---|---|
| 1 | Hồ sơ v3 được 10/11 thành viên ký APPROVE. ReviewerTwo vẫn OBJECT vì hồ sơ chưa có số liệu thực nghiệm nào. | Bước tiếp theo là cài thí nghiệm vào Mahilo để có số liệu. |
| 2 | Tuyên bố "control plane đa framework" bị loại. | Không đưa ý này làm đóng góp chính của bài báo. Bằng chứng: Electric Elves (2001–2002), MCP (2024) và A2A (2025). |
| 3 | Hướng còn lại là nghiên cứu thực nghiệm: so sánh 4 cách để agent quyết định khi nào hỏi người, trong bối cảnh nhiều người, mỗi người một agent. | Nơi nộp dự kiến: TOSEM, JAIR hoặc CSCW, tuỳ phần được nhấn mạnh. |

## Kết luận 1: kết quả bỏ phiếu và ý kiến phản đối

Hội đồng có 13 agent: `Chair` điều phối, 9 chuyên gia, 2 người phản biện (`ReviewerTwo`, `PriorArtHunter`) và `Writer`
soạn hồ sơ. 11 thành viên ký (Chair và Writer không ký). Hồ sơ được viết 3 bản:

| Bản | APPROVE | OBJECT |
|---|---|---|
| v1 | 3 | 8 |
| v2 | 7 | 4 |
| v3 | **10** | **1** (ReviewerTwo) |

Đã hết 3 bản nên hội đồng dừng và ghi nhận bất đồng, không có đồng thuận tuyệt đối.

**Ý kiến phản đối của ReviewerTwo trên v3** (tóm tắt từ biên bản):

1. Ma trận đe doạ thiếu Virtual Lab và ChatRCA, hai công trình HITL đa agent gần nhất cần đối chiếu.
2. Mâu thuẫn nội tại: mục 2 bác bỏ "quản trị 2 tầng" là kỹ thuật middleware tiêu chuẩn, nhưng mục 4 lại xếp nó là đóng góp khoa học.
3. Thay MDP của Electric Elves bằng LLM chỉ là đổi công cụ, trừ khi có mô hình lý thuyết về hiệu chuẩn độ bất định.
4. **Hồ sơ chưa có dữ liệu thực nghiệm nào, kể cả pilot.** Một kế hoạch thí nghiệm chưa đủ để coi là "bảo vệ được" ở Q1.
5. Chưa chỉ ra khác biệt định lượng giữa leo thang do LLM tự quyết và leo thang theo độ bất định của KnowNo (2023).

Reviewer Q1 thật cũng sẽ hỏi đúng câu ở điểm 4: *"Cơ chế hai tầng của Mahilo tốt hơn ở điểm nào, và có số liệu không?"*
Vì vậy **việc cần làm tiếp theo là cài thí nghiệm** (xem kết luận 3). Các điểm 1, 2, 3 và 5 cần được xử lý khi viết bản thảo.

## Kết luận 2: "control plane đa framework" bị loại

**Tuyên bố cũ:** Mahilo là lớp trung gian ("control plane") kết nối agent viết bằng nhiều framework khác nhau
(LangGraph, PydanticAI...) để chúng nói chuyện được với nhau, có broker, chính sách tin nhắn và phân quyền `can_contact`.

**Vì sao bị loại:** trong ma trận đe doạ của hồ sơ v3, dòng "Interoperability" có mức trùng "Rất cao" và ghi
"Không còn delta khoa học". Toàn bộ 10 phiếu APPROVE trên v3 đều nêu việc bỏ tuyên bố này là lý do chấp thuận. Hai nhóm
bằng chứng chính được giải thích dưới đây.

### Bằng chứng 1: Electric Elves (USC/ISI, 2001–2002)

**Trích dẫn (đã kiểm tra nguồn):**

- H. Chalupsky, Y. Gil, C. A. Knoblock, K. Lerman, J. Oh, D. V. Pynadath, T. A. Russ, M. Tambe.
  *Electric Elves: Applying Agent Technology to Support Human Organizations.* IAAI-01 (Innovative Applications of AI), 2001.
  [Trang ISI](https://www.isi.edu/results/publications/10012/electric-elves-applying-agent-technology-to-support-human-organizations/).
  Bản mở rộng: *Electric Elves: Agent Technology for Supporting Human Organizations.* AI Magazine 23(2), 2002,
  [doi:10.1609/aimag.v23i2.1637](https://doi.org/10.1609/aimag.v23i2.1637).
- P. Scerri, D. V. Pynadath, M. Tambe. *Towards Adjustable Autonomy for the Real World.* Journal of Artificial
  Intelligence Research (JAIR) 17, 2002, tr. 171–228. [doi:10.1613/jair.1037](https://doi.org/10.1613/jair.1037).
  Đây là bài mà hội đồng gọi là "Scerri et al., JAIR 2002" và là tài liệu C11 trong gói bằng chứng.

**Họ đã làm gì:** Electric Elves là hệ thống chạy thật nhiều tháng ở nhóm nghiên cứu của USC/ISI. Mỗi thành viên có
một proxy agent riêng tên "Friday". Các Friday nói chuyện với nhau để lo việc của nhóm: dời lịch họp khi có người đến
muộn, chọn người trình bày, đặt đồ ăn trưa. Bài JAIR tập trung vào **adjustable autonomy**, tức là khi nào Friday được
tự quyết và khi nào phải trả quyền về cho chủ của nó. Họ thấy cách dùng luật học máy đơn giản gây lỗi nghiêm trọng khi
chạy thật, nên chuyển sang mô hình hoá bằng MDP, gọi là "transfer-of-control strategies": agent tính chi phí làm phiền
người, chi phí chờ đợi và rủi ro quyết định sai, rồi chọn chuỗi bước chuyển quyền tốt nhất.

**Vì sao trùng với Mahilo:** hai ý mà Mahilo hay nêu như điểm mới đều đã có ở đây từ hơn 20 năm trước:

- *Mỗi người một agent đại diện*, các agent tự phối hợp với nhau thay cho người (multi-principal).
- *Agent tự quyết định khi nào hỏi người của mình* (trong Mahilo là tool `contact_human`).

Electric Elves cũng đã là một lớp hạ tầng nối nhiều loại agent khác nhau (proxy của người, agent tra cứu thông tin,
agent ghép lịch) qua một kiến trúc chung, nên ý "Mahilo là lớp trung gian kết nối các agent" cũng không mới về mặt khái niệm.

**Mahilo còn khác ở đâu:**

- Electric Elves làm việc trong miền đóng (lịch họp, đặt món) với tập hành động cố định, quyết định chuyển quyền bằng
  MDP được thiết kế tay. Mahilo dùng LLM, nên agent trao đổi bằng ngôn ngữ tự nhiên trong miền mở và quyết định hỏi người
  dựa trên ngữ cảnh hội thoại.
- Mahilo có broker tin nhắn bền vững (SQLite), phong bì ký HMAC và chính sách tin nhắn (`anti_loop`, `message_length`)
  để kiểm toán và chặn vòng lặp giữa các agent LLM, một vấn đề Electric Elves không gặp.
- **Nhưng** ReviewerTwo đã chỉ ra (điểm 3 ở trên) rằng "đổi MDP sang LLM" tự nó chưa phải đóng góp. Khác biệt này chỉ có
  giá trị nếu thí nghiệm cho thấy cách của Mahilo tốt hơn. Đó là lý do baseline "hỏi theo luật cố định" trong kết luận 3
  đóng vai một phiên bản Electric Elves tái lập.

### Bằng chứng 2: MCP (Anthropic, 2024) và A2A (Google, 2025)

> **Lưu ý:** MCP và A2A là **đặc tả kỹ thuật và chuẩn mở của ngành**, không phải bài báo qua bình duyệt (peer review).
> Khi viết bài nên trích như tài liệu kỹ thuật (đặc tả và bài công bố của tổ chức), kèm ngày truy cập.

**Trích dẫn (đã kiểm tra nguồn):**

- Anthropic. *Introducing the Model Context Protocol.* 25/11/2024.
  [anthropic.com/news/model-context-protocol](https://www.anthropic.com/news/model-context-protocol). Đặc tả: [modelcontextprotocol.io](https://modelcontextprotocol.io).
- Google. *Announcing the Agent2Agent Protocol (A2A).* Google Developers Blog, 09/04/2025. Ngày 23/06/2025 dự án được chuyển
  sang Linux Foundation: [thông cáo của Linux Foundation](https://www.linuxfoundation.org/press/linux-foundation-launches-the-agent2agent-protocol-project-to-enable-secure-intelligent-communication-between-ai-agents).
  Đặc tả: [a2a-protocol.org](https://a2a-protocol.org).

**Họ đã làm gì:**

- **MCP** chuẩn hoá cách một ứng dụng AI kết nối với *công cụ và nguồn dữ liệu* (agent-to-tool): server MCP công bố tool,
  resource và prompt, mọi client hỗ trợ MCP đều gọi được, bất kể model hay framework.
- **A2A** chuẩn hoá cách *agent nói chuyện với agent* (agent-to-agent) qua các nhà cung cấp và framework khác nhau: mỗi
  agent công bố "Agent Card" mô tả năng lực, các agent giao việc (task) và trao đổi tin nhắn qua HTTP/JSON-RPC.

**Vì sao trùng với Mahilo:** tuyên bố "Mahilo kết nối được agent viết bằng LangGraph, PydanticAI..." chính là bài toán
A2A giải ở tầng giao thức, còn phần nối agent với tool là bài toán của MCP. Cả hai đã là chuẩn được nhiều công ty lớn
hỗ trợ. Nếu bài báo lấy khả năng liên thông làm đóng góp chính, reviewer sẽ trả lời ngay là "đã có rồi", và phần adapter
của Mahilo sẽ bị coi là kỹ thuật phần mềm. Khảo sát trong thư mục dự án (`mahilo-papers/tong-quan-paper-tuong-tu-mahilo.pdf`)
cũng đã kết luận như vậy.

**Mahilo còn khác ở đâu** (theo phản hồi của ProtocolExpert và CscwResearcher trong biên bản):

- MCP và A2A là tầng truyền tải. Chúng không có khái niệm "mỗi agent thuộc về một người cụ thể" và không quy định khi nào
  agent phải hỏi người đó.
- A2A cho agent gửi tin cho nhau nhưng không có tầng chính sách trung gian giữa các bên có lợi ích khác nhau (ai được nói
  với ai qua `can_contact`, chặn vòng lặp, ghi nhật ký kiểm toán).
- Vì vậy Mahilo có thể *dùng* MCP/A2A làm lớp truyền tải bên dưới, còn phần đáng nghiên cứu nằm ở tầng trên: điều phối
  nhiều người, mỗi người một agent, và quyết định khi nào hỏi người. Đây là lý do tuyên bố bị thu hẹp thay vì bỏ hẳn dự án.

## Kết luận 3: hướng còn lại là nghiên cứu thực nghiệm

Thay vì nói "Mahilo có kiến trúc mới", bài báo trả lời một câu hỏi đo được: **agent nên hỏi người khi nào?** Hỏi quá
nhiều thì làm phiền, hỏi quá ít thì dễ sai.

**4 điều kiện so sánh** (C0–C3 trong hồ sơ v3):

| | Chính sách | Mô tả | Công trình đại diện |
|---|---|---|---|
| C0 | Không bao giờ hỏi | Agent tự quyết hết. Nhanh nhưng dễ sai. | ChatDev |
| C1 | Luôn hỏi | Mọi bước đều chờ người duyệt. Chính xác nhưng làm phiền liên tục. | HULA, ChatRCA |
| C2 | Hỏi theo luật cố định | Ví dụ việc liên quan tới tiền hay xoá dữ liệu thì hỏi. | Electric Elves (tái lập) |
| C3 | Hai tầng của Mahilo | Tầng 1: ràng buộc cứng chặn việc rủi ro cao. Tầng 2: agent tự đánh giá đủ thông tin chưa rồi mới quyết định hỏi người của mình. | Mahilo |

> Hiện trạng mã: Mahilo đã có tầng "agent tự quyết hỏi người" qua tool `contact_human` (do prompt điều khiển) và chính
> sách tin nhắn ở broker. Phần **ràng buộc cứng** và **hiệu chuẩn độ bất định** của C3 mới là đề xuất trong hồ sơ v3,
> chưa được cài. Đây là việc phải làm trước khi chạy thí nghiệm.

**Bối cảnh:** nhiều người làm việc cùng nhiều agent, mỗi người một agent đại diện. Kịch bản có sẵn để dùng: dev team review
code (`MAHILO_EXAMPLE=devteam`) và hội đồng nghiên cứu (`MAHILO_EXAMPLE=research`). Điểm khác các paper trước là bối cảnh
*nhiều người, mỗi người một agent*, chứ không phải một người điều khiển nhiều agent.

**Đo lường:**

- Chất lượng kết quả (tỉ lệ hoàn thành nhiệm vụ đúng).
- Số lần làm phiền người (số lần hỏi trên mỗi nhiệm vụ).
- Số lỗi bị lọt qua (lỗi đáng ra phải hỏi người mà không hỏi).
- Khi có người thật: tải nhận thức theo thang NASA-TLX.

**Giả thuyết chính** (hồ sơ v3): C3 đạt chất lượng gần bằng C1 (giảm không quá 5%) nhưng làm phiền người ít hơn hẳn
(tải nhận thức giảm ít nhất 30%), và tốt hơn C0 rõ rệt ở kịch bản phức tạp. Nếu đúng, đây là bằng chứng chính cho bài báo.

**Lộ trình đề xuất của hội đồng:** mô phỏng trước (khoảng 200 kịch bản, dùng LLM đóng vai người), sau đó user study với
24–32 người thật (thiết kế within-subjects), đăng ký trước giả thuyết trên OSF và công bố nhật ký kiểm toán.

**Nơi nộp:**

- **ACM TOSEM** (tạp chí Q1 về kỹ thuật phần mềm): hợp nếu thí nghiệm dùng kịch bản dev team review code.
- **JAIR** (tạp chí AI; nơi đã đăng bài adjustable autonomy của Electric Elves): hợp nếu nhấn vào cơ chế ra quyết định của agent.
- **CSCW** (hội nghị hàng đầu về làm việc nhóm có máy tính hỗ trợ): hợp nếu nhấn vào trải nghiệm người dùng khi cộng tác.

## Việc cần theo dõi

- [ ] Cài 4 chính sách hỏi người (C0–C3) thành tuỳ chọn cấu hình của Mahilo, kể cả ràng buộc cứng và tín hiệu độ bất định cho C3.
- [ ] Bộ kịch bản có đáp án đúng để đếm chất lượng và lỗi lọt qua (bắt đầu từ `devteam`).
- [ ] Chạy mô phỏng và ghi số liệu: chất lượng, số lần hỏi, lỗi lọt qua.
- [ ] Bổ sung Virtual Lab, ChatRCA, KnowNo vào phần so sánh khi viết bản thảo (ý kiến 1 và 5 của ReviewerTwo).
- [ ] Đối chiếu trực tiếp với MPAC, GAIA, Present, HiL-Bench và Act or Escalate (mục E của evidence pack) trong phần related work.
- [ ] Thêm baseline leo thang tối ưu theo chi phí (Act or Escalate) và điều kiện có phụ thuộc giữa các principal.
- [ ] Bỏ "control plane đa framework" khỏi phần đóng góp của bài báo. Có thể giữ làm một mục kiến trúc phụ.
