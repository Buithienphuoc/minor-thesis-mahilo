# Các kịch bản sử dụng Mahilo

Tài liệu kỹ thuật này liệt kê **mọi kịch bản Mahilo-Scala đã dùng, đang làm và sẽ làm**: mỗi kịch bản có bộ agent,
vai trò từng agent, luồng tương tác và trạng thái. Phần 3 đề xuất các kịch bản mới, ưu tiên **nghiên cứu khoa học cần
tranh luận sâu từ nhiều ngành** (vật lý, hoá học, thiên văn, công nghệ thông tin).

Mục tiêu dài hạn: dùng Mahilo để **biến nghiên cứu đã có về mặt lý thuyết nhưng chưa thành sản phẩm thành thứ làm ra được**.
Vì vậy mỗi kịch bản nghiên cứu phải kết thúc bằng một **sản phẩm cụ thể** (đặc tả MVP, danh mục vật tư, kế hoạch thí nghiệm,
mã nguồn hoặc backlog), không dừng ở một cuộc thảo luận.

> Trạng thái: ✅ đã có trên `main` · 🔄 đang làm (PR mở) · 📝 đề xuất trong tài liệu này · 💤 ý tưởng, chưa lên lịch

---

## 1. Mahilo giải quyết được loại bài toán nào

Mahilo không phải một framework "một agent thông minh hơn". Nó là **hạ tầng cho nhiều agent (và nhiều người) nói chuyện
với nhau có kiểm soát**:

| Khả năng của Mahilo | Dùng cho kịch bản nào |
|---|---|
| `chat_with_agent` qua `MessageBroker` (hàng đợi, retry, lưu SQLite) | agent hỏi nhau, chờ nhau trả lời bất đồng bộ |
| `ContactRule` (ai được nói với ai) | phân quyền: reviewer chỉ nói với tác giả, chuyên gia không tự liên hệ người dùng... |
| `AgentRole.Orchestrator` / `Expert` | một agent điều phối, nhiều agent chuyên môn |
| Mỗi agent một engine / một LLM | đa dạng góc nhìn thật sự: Claude, GPT, Gemini, model local cho từng vai |
| `contact_human` + WebSocket mỗi agent | người thật tham gia ở đúng chỗ (duyệt, trả lời câu hỏi chuyên môn) |
| Policy (`anti_loop`, `message_length`, ...) | chặn vòng lặp vô tận khi agent tranh luận |
| Telemetry + giao diện web (tab mỗi agent, luồng tin) | quan sát và ghi lại toàn bộ cuộc thảo luận |
| `CustomTool` + "bảng" dùng chung (như `ReviewBoard`) | giữ trạng thái có cấu trúc mà không nhét hết vào tin nhắn |

Kịch bản phù hợp nhất với Mahilo là bài toán **cần nhiều góc nhìn độc lập, phải phản biện qua lại, và có điều kiện dừng rõ
ràng** (mọi người cùng đồng ý, hoặc người thật quyết định).

---

## 2. Các kịch bản đã có và đang làm

### 2.1 Điều phối dịch vụ sửa chữa nhà (`MAHILO_EXAMPLE=dispatcher`) ✅

Port từ ví dụ `examples/centralized` của Mahilo Python. Mã: `bootstrap/templates/CentralizedTemplates.scala`.

| Agent | Vai | Việc |
|---|---|---|
| `dispatcher` | Orchestrator | nói chuyện với khách, chọn chuyên gia, tóm tắt câu trả lời |
| `plumber` | Expert (proxy) | đại diện cho thợ ống nước thật, hỏi thợ rồi trả lời dispatcher |
| `mold_specialist` | Expert (proxy) | đại diện cho chuyên gia xử lý nấm mốc |

Luồng:

```
khách ─► dispatcher ─chat_with_agent─► plumber ◄─► thợ thật (WebSocket của plumber)
                    ◄────────────── plumber trả lời
khách ◄─ dispatcher tóm tắt
```

Điểm đáng học: agent **proxy** đại diện cho một người thật, người thật trả lời qua tab của agent đó.

### 2.2 Team of agents: Sales / Product / Marketing (`MAHILO_EXAMPLE=team`) ✅

Port từ `examples/team_of_agents/control_plane.py`. Mã: `bootstrap/templates/TeamOfAgentsTemplates.scala`, `TeamBrain.scala`.

| Agent | Vai | Engine | Tool |
|---|---|---|---|
| `SalesAgent` | Orchestrator | engine gốc (`ToolLoopEngine`) | `analyze_lead_sources`, `collect_feature_feedback`, `generate_sales_insights` |
| `ProductAgent` | Expert | PydanticAI (Python, qua REST) | `analyze_feature_request`, `get_product_roadmap`, `analyze_usage_patterns` |
| `MarketingAgent` | Expert | LangGraph4j | `analyze_content_performance`, `research_trending_topics`, `generate_content_calendar` |

Luồng 1: người dùng → Sales "phân tích cuộc gọi" → "hỏi product đi" → Product trả lời Sales → Sales báo người dùng.
Luồng 2: người dùng → Marketing "có tính năng mới" → lên lịch nội dung → hỏi Sales kênh nào nhiều lead → Marketing đề xuất.

Điểm đáng học: **ba engine khác nhau** (Scala, LangGraph4j, Python) dùng chung một lõi Mahilo.

### 2.3 Dev team review code (`MAHILO_EXAMPLE=devteam`) 🔄 [PR #11](https://github.com/Buithienphuoc/minor-thesis-mahilo/pull/11)

Mã: `bootstrap/devteam/*`. Mỗi thành viên có thể dùng một LLM riêng (`MAHILO_DEVTEAM_*_LLM`).

| Agent | Vai | Soi gì |
|---|---|---|
| `Author` | Orchestrator | viết code, sửa theo review |
| `BugReviewer` | Expert | tính đúng, edge case, rò rỉ tài nguyên |
| `DesignReviewer` | Expert | clean code, thiết kế |
| `SecurityReviewer` | Expert | bảo mật, test |

Luồng: `submit_code` v1 → nhờ 3 reviewer → mỗi reviewer `get_code` → `post_review` (APPROVE / REQUEST_CHANGES, comment `[Lx]`)
→ Author `review_status` → sửa và `submit_code` v2 → ... → cả ba approve → `contact_human`.

Điểm đáng học: **"bảng" dùng chung** (`ReviewBoard`) giữ trạng thái có cấu trúc, còn tin nhắn vẫn đi qua Mahilo; vòng lặp có
**điều kiện dừng** rõ (cả ba approve). Mẫu này được tái dùng cho các kịch bản nghiên cứu bên dưới.

### 2.3b Hội đồng thẩm định tính mới của chính Mahilo (`MAHILO_EXAMPLE=novelty`) ✅

Mã: `bootstrap/novelty/*`. 13 agent: `Chair`, 9 chuyên gia (hệ đa agent, HCI/HITL, CSCW, kiến trúc phần mềm, giao thức
MCP/A2A, rà soát tài liệu, thiết kế đánh giá, thực tế ngành, đạo đức), 2 người phản biện (`ReviewerTwo`, `PriorArtHunter`)
và `Writer`. Đọc chung một gói bằng chứng đã kiểm nguồn, tranh luận quan điểm → N vòng phản biện ↔ phản hồi → hồ sơ bằng
chứng → ký duyệt; hết số bản mà còn OBJECT thì ghi nhận bất đồng. Với LLM thật, mỗi thành viên chạy qua `BoardTurnEngine`
(một lời gọi LLM mỗi lượt, tự nộp lên bảng). Lần chạy thật đầu tiên: [docs/novelty-council](novelty-council/README.md).
Hướng dẫn: [user guide, mục 3d](user-guide.md#3d-hội-đồng-thẩm-định-tính-mới-mahilo-có-đủ-mới-để-qua-q1-không).
**Kết luận và hướng đi tiếp** (bỏ phiếu 10/1, loại "control plane đa framework", thí nghiệm 4 chính sách hỏi người): [novelty-assessment.md](novelty-assessment.md).

### 2.4 Phòng khám ảo (repo `LangGraphLangChainScalaDemo`) ✅, chưa dùng Mahilo

Không chạy trên Mahilo: một agent LangChain4j + graph LangGraph4j (phân loại ý định, triage, đặt lịch, RAG tài liệu y tế,
guardrail). Ghi ở đây vì là ứng viên port sang Mahilo (mục 3.7).

### 2.5 Ví dụ trong tài liệu, chưa có mã 💤

- `restaurant` (User Guide mục 8): ví dụ cách tự thêm bộ agent mới.
- "scenario 911" (ghi chú trong bản phân tích kiến trúc Mahilo Python): điều phối cấp cứu.

---

## 3. Kịch bản đề xuất

Mọi kịch bản nghiên cứu dưới đây dùng chung một khung:

1. **Đóng khung câu hỏi** (framing): câu hỏi nghiên cứu + sản phẩm cuối cần ra.
2. **Quan điểm độc lập**: mỗi chuyên gia trả lời *trước khi* thấy ý của người khác (tránh hiệu ứng bầy đàn).
3. **Phản biện**: một agent chuyên đi tìm lỗ hổng (giả định ngầm, sai bậc độ lớn, đã có người làm, không kiểm chứng được).
4. **Phản hồi phản biện**: mỗi chuyên gia sửa, rút lại hoặc bảo vệ luận điểm.
5. **Tổng hợp thành sản phẩm**: một agent kỹ sư viết sản phẩm cụ thể (đặc tả, BOM, kế hoạch thí nghiệm, backlog).
6. **Ký duyệt**: mọi chuyên gia và người phản biện APPROVE hoặc OBJECT; có OBJECT thì kỹ sư sửa và nộp bản mới.
7. Cả hội đồng approve → báo người thật.

Mỗi chuyên gia nên chạy bằng **một LLM khác nhau** (như dev team) để góc nhìn thật sự độc lập, không phải một model đóng nhiều vai.

### 3.1 Hội đồng nghiên cứu liên ngành: từ lý thuyết đến sản phẩm (`MAHILO_EXAMPLE=research`) 🔄 ưu tiên 1

Đã có bản LLM giả lập: mã ở `bootstrap/research/*`, test ở `ResearchSpec`, cách chạy ở User Guide mục 3c.

Kịch bản chính của tài liệu này. Người dùng đưa một hướng nghiên cứu đã có lý thuyết; hội đồng tranh luận qua nhiều vòng và
ra **hồ sơ "lý thuyết → sản phẩm"** có thể bắt tay làm ngay.

**Agent**

| Agent | Vai | Góc nhìn | Liên hệ được với |
|---|---|---|---|
| `PI` (chủ nhiệm đề tài) | Orchestrator | đặt câu hỏi, điều phối các vòng, quyết định khi nào đủ đồng thuận | mọi agent, người dùng |
| `Physicist` | Expert | định luật bảo toàn, cân bằng năng lượng, bậc độ lớn, giới hạn lý thuyết | `PI` |
| `Chemist` | Expert | vật liệu, phản ứng, tổng hợp, độ bền, an toàn hoá chất, chi phí nguyên liệu | `PI` |
| `Astronomer` | Expert | khí quyển, bức xạ, quan sát, dữ liệu thiên văn công khai, đo đạc từ xa | `PI` |
| `ComputerScientist` | Expert | mô phỏng, mô hình dữ liệu, phần mềm, phần cứng nhúng, tính khả thi tính toán | `PI` |
| `Skeptic` (phản biện) | Expert | giả định ngầm, nhầm bậc độ lớn, prior art, khả năng kiểm chứng (falsifiability) | `PI` |
| `Engineer` (kỹ sư sản phẩm) | Expert | biến đồng thuận thành sản phẩm làm được: MVP, BOM, thí nghiệm, mốc, rủi ro, TRL | `PI` |

Chuyên gia chỉ nói với `PI` (`ContactRule.Only`), giống reviewer chỉ nói với `Author`: tránh agent nói chéo vô tận, và
`PI` luôn biết hội đồng đang ở bước nào.

**Bảng nghiên cứu `ResearchBoard`** (cùng mẫu với `ReviewBoard`): chủ đề, các giai đoạn, đóng góp của từng người theo
giai đoạn, các phiên bản sản phẩm và chữ ký duyệt. Giai đoạn tự chuyển khi đủ người nộp:

| Giai đoạn | Ai phải nộp | Tool | Xong khi |
|---|---|---|---|
| `positions` | Physicist, Chemist, Astronomer, ComputerScientist | `post_contribution` | cả 4 đã nộp |
| `critique` | Skeptic | `post_contribution` | Skeptic nộp |
| `rebuttal` | 4 chuyên gia ngành | `post_contribution` | cả 4 đã nộp |
| `synthesis` | Engineer | `submit_artifact` | có phiên bản mới |
| `signoff` | 4 chuyên gia + Skeptic | `sign_off` (APPROVE / OBJECT) | cả 5 đã ký. Có OBJECT → về `synthesis` (bản mới); tất cả APPROVE → `done` |

**Tool**

| Ai | Tool | Việc |
|---|---|---|
| `PI` | `open_topic(question, deliverable)` | mở đề tài mới, về giai đoạn `positions` |
| `PI` | `board_status` | giai đoạn hiện tại, ai đã nộp, ai còn thiếu, **bước tiếp theo** |
| mọi thành viên | `read_board` | đọc đề tài, mọi đóng góp và bản sản phẩm mới nhất |
| chuyên gia, Skeptic | `post_contribution(content)` | nộp quan điểm / phản biện / phản hồi cho giai đoạn hiện tại |
| `Engineer` | `submit_artifact(content, changes)` | nộp bản sản phẩm mới |
| chuyên gia, Skeptic | `sign_off(verdict, comments)` | ký duyệt bản sản phẩm mới nhất |

**Luồng**

```
người dùng ─► PI ─open_topic─► [ResearchBoard: positions]
PI ─chat_with_agent─► Physicist, Chemist, Astronomer, ComputerScientist   (song song)
  mỗi người ─read_board─► post_contribution ─chat_with_agent─► PI
PI ─board_status─► "positions xong, tới critique" ─► Skeptic ─read_board─► post_contribution ─► PI
PI ─► 4 chuyên gia "phản hồi phản biện" ─► post_contribution (rebuttal) ─► PI
PI ─► Engineer ─read_board─► submit_artifact v1 ─► PI
PI ─► 5 người ký ─► sign_off ─► PI ─board_status─►
       ├─ có OBJECT ─► Engineer sửa ─► submit_artifact v2 ─► ký lại ... (lặp)
       └─ tất cả APPROVE ─► contact_human: "hồ sơ sẵn sàng, đây là tóm tắt"
```

**Sản phẩm cuối** (artifact) theo khuôn cố định để luôn làm được:

1. Mục tiêu sản phẩm và người dùng
2. Giả thuyết kiểm chứng được (H1, H2, ...) với tiêu chí thành công đặt **trước** khi đo
3. Thiết kế MVP / mẫu thử
4. Danh mục vật tư (BOM) và chi phí ước tính
5. Kế hoạch thí nghiệm theo tuần
6. Phần mềm / dữ liệu cần viết
7. Rủi ro và cách giảm
8. Mức sẵn sàng công nghệ (TRL) hiện tại → mục tiêu

**Demo LLM giả lập**: đề tài *"Làm mát bức xạ thụ động ban ngày (PDRC) cho mái nhà ở khí hậu nhiệt đới ẩm"*. Lý thuyết đã có
(Raman et al., *Nature* 2014; Mandal et al., *Science* 2018; sơn BaSO₄ của Li et al., *ACS AMI* 2021), sản phẩm thương mại có
nhưng đắt và gần như chưa có dữ liệu đo ở khí hậu như TP.HCM. Bốn ngành đều có việc thật:

- **Vật lý**: cân bằng công suất `P_net = P_rad(T) − P_atm(T_amb) − P_sun − P_cond+conv`; vì nắng ~1000 W/m², hấp thụ 5% đã
  là 50 W/m² nên cần phản xạ mặt trời ≥ 0,95.
- **Hoá học**: sơn BaSO₄ nồng độ cao trong chất kết dính acrylic; bám bẩn và tia UV làm giảm phản xạ theo thời gian.
- **Thiên văn**: "cửa sổ khí quyển" 8–13 µm, phụ thuộc lượng hơi nước có thể kết tủa (PWV), giống bài toán chọn địa điểm đài
  quan sát; cảm biến mây hồng ngoại nhìn thiên đỉnh mà đài thiên văn vẫn dùng đo được "nhiệt độ bầu trời".
- **CNTT**: mô hình bầu trời, mô phỏng tiết kiệm năng lượng theo dữ liệu thời tiết, bộ ghi dữ liệu ESP32, phân tích.

Sản phẩm cuối của demo: **bộ kit thử nghiệm PDRC-VN** (sơn, 3 hộp đo đối chứng, cảm biến, firmware, kế hoạch 12 tuần).
Vòng ký đầu có 2 OBJECT (thiếu phép đo phổ phản xạ; tiêu chí thành công chưa đăng ký trước), bản 2 được cả hội đồng approve.

**Đề tài khác chạy được trên cùng hội đồng** (đều có lý thuyết, ít hoặc chưa có sản phẩm):

| Đề tài | Vì sao cần nhiều ngành | Sản phẩm cuối |
|---|---|---|
| Pin nhiệt điện ban đêm dùng làm lạnh bức xạ (Raman, Fan, *Joule* 2019) | vật lý (nhiệt điện), hoá (vật liệu phát xạ), thiên văn (bầu trời đêm), CNTT (đo, tối ưu) | mẫu thử thắp đèn LED ban đêm + bộ đo |
| Giao thoa cường độ (hiệu ứng Hanbury Brown–Twiss) với SPAD giá rẻ cho kính nghiệp dư | vật lý lượng tử quang, thiên văn, CNTT (bộ tương quan trên FPGA/GPU, đồng bộ GPS) | thiết kế 2 trạm + phần mềm tương quan |
| Nhận diện phân tử liên sao từ vạch phổ chưa định danh (dữ liệu ALMA công khai) | hoá lượng tử, vật lý phổ, thiên văn, CNTT (tính phổ quay, khớp vạch) | công cụ mã nguồn mở gợi ý phân tử cho vạch lạ |
| Hấp thụ CO₂ từ không khí bằng vật liệu khung kim loại hữu cơ (MOF) chạy bằng nhiệt mặt trời | hoá (MOF), vật lý (truyền nhiệt), CNTT (điều khiển chu trình), thiên văn (bức xạ mặt trời theo vĩ độ) | mẫu thử để bàn + mô hình chu trình |

### 3.2 Từ bài báo đến mẫu thử: kiểm chứng tái lập (`MAHILO_EXAMPLE=paper2proto`) 📝 ưu tiên 2

Đầu vào là **một bài báo cụ thể** (PDF / arXiv). Khác 3.1 ở chỗ trước khi bàn sản phẩm phải **tái lập được kết quả chính** của bài.

| Agent | Vai | Việc |
|---|---|---|
| `Lead` | Orchestrator | nhận bài báo, chia việc, báo người dùng |
| `Reader` | Expert | trích giả thuyết, phương trình, tham số, hình kết quả chính |
| `Reproducer` | Expert (CNTT) | viết mô phỏng / notebook tái tạo hình chính, báo độ lệch |
| `DomainChecker` ×1–2 | Expert | kiểm tham số có hợp lý vật lý / hoá học không, phát hiện giả định ẩn |
| `PriorArtScout` | Expert | tìm đã có ai làm sản phẩm chưa, khác gì |
| `Engineer` | Expert | backlog mẫu thử, chỉ dựa trên phần đã tái lập được |

Luồng: `Reader` → `Reproducer` (vòng lặp sửa tới khi lệch < ngưỡng hoặc kết luận "không tái lập được") → `DomainChecker` +
`PriorArtScout` song song → `Engineer` → ký duyệt như 3.1. Sản phẩm: **báo cáo tái lập + notebook + backlog mẫu thử**.
Cần thêm tool đọc PDF và chạy code trong sandbox, nên làm sau 3.1.

### 3.3 Hội đồng phản biện bài báo (`MAHILO_EXAMPLE=peerreview`) 📝 ưu tiên 3

Tổng quát hoá dev team: "code" thành "bản thảo". `Author` nộp bản thảo, `Editor` (orchestrator) mời 3 reviewer khác ngành
(phương pháp, thống kê, chuyên ngành), vòng sửa tới khi accept. Tái dùng gần như nguyên `ReviewBoard` và PR view (diff giữa
các bản thảo, comment theo đoạn `[P3]` thay cho `[L12]`). Sản phẩm: bản thảo đã sửa + thư trả lời reviewer.

### 3.4 Tranh luận đối kháng có trọng tài: quyết định đi / không đi (`MAHILO_EXAMPLE=debate`) 📝

Cho câu hỏi kiểu "có nên đầu tư làm X không": hai đội `Pro` / `Contra` (mỗi đội một chuyên gia vật lý + một CNTT), `Judge`
chấm theo rubric công khai (bằng chứng, bậc độ lớn, chi phí, rủi ro), tối đa N vòng (policy `anti_loop`). Ví dụ: "Kính
thiên văn vô tuyến ở mặt khuất Mặt Trăng có khả thi trước 2035 không". Sản phẩm: **biên bản quyết định** + tiêu chí go/no-go
đo được + thí nghiệm rẻ nhất để gỡ bất định lớn nhất.

### 3.5 Thiết kế thí nghiệm phòng lab (`MAHILO_EXAMPLE=labplan`) 📝

`Chemist` (orchestrator), `SafetyOfficer`, `Statistician` (thiết kế thí nghiệm, cỡ mẫu), `InstrumentEngineer`, `Procurement`.
Sản phẩm: **quy trình thí nghiệm**, phiếu an toàn hoá chất, ma trận thí nghiệm (DoE), danh sách mua. Có `contact_human` bắt
buộc trước bước có hoá chất nguy hiểm. Hợp làm bước tiếp theo sau 3.1 khi hồ sơ cần thí nghiệm thật.

### 3.6 Lập kế hoạch chiến dịch quan sát thiên văn (`MAHILO_EXAMPLE=observing`) 📝

`Astronomer` (orchestrator), `InstrumentPhysicist` (giới hạn thiết bị, tỷ số tín hiệu/nhiễu), `DataEngineer` (pipeline xử lý
ảnh), `Scheduler` (thời tiết, pha Mặt Trăng, độ cao thiên thể). Ví dụ: đo đường cong ánh sáng ngoại hành tinh với kính
nghiệp dư. Sản phẩm: **lịch quan sát + mã pipeline + ước tính SNR**.

### 3.7 Phòng khám ảo trên Mahilo (`MAHILO_EXAMPLE=clinic`) 💤

Port demo phòng khám (2.4) sang nhiều agent: `Receptionist` (orchestrator), `TriageNurse`, `Doctor` (proxy cho bác sĩ thật),
`Pharmacist` (tương tác thuốc). Không thuộc nghiên cứu khoa học, để sau.

---

## 4. Thứ tự làm đề xuất

| Bước | Kịch bản | Lý do |
|---|---|---|
| 1 | 3.1 `research` với LLM giả lập + video demo | khung chung cho mọi kịch bản nghiên cứu; tái dùng mẫu `ReviewBoard` của dev team |
| 2 | 3.1 với LLM thật, mỗi chuyên gia một model | kiểm tra góc nhìn có thật sự khác nhau không |
| 3 | 3.3 `peerreview` | rẻ, gần như tái dùng nguyên dev team |
| 4 | 3.2 `paper2proto` | cần tool đọc PDF và chạy code, giá trị cao cho mục tiêu "lý thuyết → sản phẩm" |
| 5 | 3.4, 3.5, 3.6 | theo nhu cầu đề tài thật |

## 5. Ghi chú thiết kế chung

- **Một kiểu một file**, như phần còn lại của repo. Mỗi kịch bản một package `bootstrap/<tên>/`.
- **LLM giả lập trước**: mỗi kịch bản có "bộ não" giả lập (như `DevTeamBrain`) để demo, test và quay video không cần key.
  Bộ não giả lập chỉ thay phần "suy nghĩ"; tool calling, hàng đợi, `chat_with_agent`, `contact_human` đều chạy thật.
- **LLM riêng cho từng vai**: biến `MAHILO_<KỊCH_BẢN>_<VAI>_LLM=provider[:model]`, dùng lại `LlmChoice` / `LlmClients`.
- **Điều kiện dừng nằm trong bảng**, không nằm trong prompt: bảng biết khi nào đủ người nộp, prompt chỉ đọc `NEXT:` mà bảng trả về.
  Nhờ vậy model yếu cũng không lạc vòng.
- **Giao diện web**: mỗi kịch bản có API `GET /api/<kịch bản>/...` và một khung riêng (như PR view của dev team).
