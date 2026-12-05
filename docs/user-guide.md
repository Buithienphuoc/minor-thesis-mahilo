# Hướng dẫn sử dụng Mahilo-Scala

Tài liệu này đi từng bước cho từng tình huống sử dụng. Mọi lệnh chạy từ thư mục gốc của repo, trừ khi ghi khác.

| # | Tình huống | Cần API key? |
|---|-----------|:---:|
| 0 | [Cài đặt](#0-cài-đặt) (có [hướng dẫn riêng cho Windows](#0b-chạy-trên-windows-powershell)) | |
| 1 | [Demo nhanh trong 1 terminal](#1-demo-nhanh-trong-1-terminal) | Không |
| 2 | [Ví dụ Dispatcher ↔ Plumber: server + client cho từng agent](#2-ví-dụ-dispatcher--plumber-server--client-cho-từng-agent) | Không |
| 3 | [Ví dụ Team of Agents: 3 agent, 3 engine (native, LangGraph4j, PydanticAI)](#3-ví-dụ-team-of-agents-3-agent-3-engine) | Không |
| 3b | [Dev team: 1 tác giả + 3 reviewer review code tới khi cùng approve](#3b-dev-team-tác-giả--3-reviewer-review-code) | Không |
| 4 | [Dùng LLM thật: Claude, OpenAI, Ollama, LangChain4j](#4-dùng-llm-thật) | Có (trừ Ollama) |
| 4a | [LLM miễn phí, không cần thẻ: fake, Ollama, Gemini](#4a-llm-miễn-phí-không-cần-thẻ) | Không (Gemini: key miễn phí) |
| 5 | [Gọi bằng REST thay cho CLI](#5-gọi-bằng-rest-thay-cho-cli) | |
| 6 | [Quan sát hệ thống: tin nhắn, hội thoại, metrics](#6-quan-sát-hệ-thống) | |
| 7 | [Policy: bật, tắt, tự viết](#7-policy) | |
| 8 | [Tạo agent và tool của riêng bạn](#8-tạo-agent-và-tool-của-riêng-bạn) | |
| 9 | [Đổi engine cho một agent: LangGraph4j, PydanticAI, engine tự viết](#9-đổi-engine-cho-một-agent) | |
| 10 | [Lưu trữ SQLite, khởi động lại, ký HMAC](#10-lưu-trữ-khởi-động-lại-ký-hmac) | |
| 11 | [Chạy test](#11-chạy-test) | |
| 12 | [Xử lý sự cố](#12-xử-lý-sự-cố) | |

Bản đồ nhanh:

```
                  ┌──────────── Mahilo-Scala server (cổng 8000) ────────────┐
CLI / WebSocket ─►│  /ws/<agent>      ChatUseCase ─► AgentRuntime ─► engine │──► LLM (Claude, OpenAI, Ollama, giả lập)
curl / REST ─────►│  /chat/<agent>    MessageBroker ─► hàng đợi ─► agent    │
                  │  /messages, /metrics, /policies ...                     │◄─► pydanticai-engine (Python, cổng 8001)
                  └──────────────────────────────────────────────────────────┘
```

---

## 0. Cài đặt

1. Cài **JDK 21** (`java -version`; JDK 17+ đều chạy, nhưng JDK 24+ in thêm cảnh báo `sun.misc.Unsafe`, xem mục 0b) và **sbt** 1.10+ (https://www.scala-sbt.org/download).
2. (Chỉ cần cho tình huống 3 và 9 với PydanticAI) Cài **Python 3.11+**.
3. Clone và build:

   ```bash
   git clone https://github.com/Buithienphuoc/minor-thesis-mahilo.git
   cd minor-thesis-mahilo
   sbt compile
   ```

   Lần đầu sbt tải thư viện nên mất vài phút.

4. (Tuỳ chọn) Cài service PydanticAI:

   ```bash
   cd engines/pydanticai-engine
   python3 -m venv .venv
   . .venv/bin/activate          # Windows: .venv\Scripts\activate
   pip install -e ".[dev]"        # thêm ",anthropic" (Claude) hoặc ",openai" nếu muốn dùng model thật
   cd ../..
   ```

> Nếu Maven Central trả lỗi 429 (bị giới hạn tốc độ), xem [mục 12](#12-xử-lý-sự-cố).

5. (Tuỳ chọn) Tạo file cấu hình `.env` từ file mẫu, rồi điền API key:

   ```bash
   cp .env.example .env          # Windows: copy .env.example .env
   ```

   Server đọc `.env` ở thư mục gốc repo khi khởi động; biến môi trường thật được ưu tiên hơn. `.env` đã nằm trong `.gitignore` nên key không bị commit.

### 0b. Chạy trên Windows (PowerShell)

Các lệnh trong guide viết theo bash. Trên Windows dùng PowerShell như sau:

1. **Nên dùng JDK 21 (LTS).** JDK 24/25 vẫn chạy được. `build.sbt` đã tắt các cảnh báo của chương trình (`sun.misc.Unsafe`, `System::load` của sqlite-jdbc, `IOApp main is running on a thread other than the main thread`). Riêng 4 dòng `WARNING: ... sun.misc.Unsafe ...` đầu tiên do chính sbt in ra khi khởi động thì vẫn còn. Đó **không phải lỗi**, JDK 21 không in chúng.
2. **Cho terminal hiển thị tiếng Việt** (nếu không sẽ thấy `M├¼nh ─æ├ú...`):

   ```powershell
   chcp 65001
   [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
   ```

   Hoặc dùng Windows Terminal (mặc định UTF-8). Script `scripts\mahilo-connect.ps1` tự làm bước này.
3. **Đặt biến môi trường** theo cú pháp PowerShell (hoặc ghi vào `.env`, gọn hơn):

   ```powershell
   $env:MAHILO_LLM = "scripted"
   sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
   ```

   Lệnh bash `MAHILO_LLM=scripted sbt ...` tương đương với hai dòng trên. Biến đặt bằng `$env:` chỉ sống trong cửa sổ PowerShell đó.
4. **Mở client cho từng agent:**

   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\mahilo-connect.ps1 --agent-name dispatcher
   ```

   Hoặc dùng Git Bash và chạy `scripts/mahilo-connect.sh` như trên Linux.
5. **Service Python (ví dụ team):**

   ```powershell
   cd engines\pydanticai-engine
   python -m venv .venv
   .venv\Scripts\Activate.ps1
   pip install -e ".[dev,anthropic]"
   $env:PYDANTICAI_MODEL = "demo"      # hoặc "anthropic:claude-opus-5-5" (cần $env:ANTHROPIC_API_KEY)
   uvicorn mahilo_pydanticai.app:app --port 8001
   ```

Nếu bạn đang chạy bản `mahilo-scala-src.zip` cũ thì nên clone repo về (bước 3 ở trên): bản zip chưa có ví dụ team, CLI và Claude.

---

## 0c. Giao diện web (thay cho nhiều cửa sổ terminal)

Thay vì mở mỗi agent một cửa sổ PowerShell/terminal chạy CLI, mở trình duyệt vào giao diện web mà server phục vụ sẵn:

```bash
sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"      # .env: MAHILO_LLM=fake để chạy không cần key
# rồi mở http://localhost:8000/   (tự chuyển sang /ui/)
```

![Giao diện web, chế độ song song](web-ui.png)

- **Mỗi agent một tab**, mỗi tab một WebSocket `/ws/{agent}`, y như một terminal chạy `mahilo-connect`. Tab
  **xanh dương** là agent điều phối (Orchestration: `dispatcher`, `SalesAgent`), tab **xanh lá** là agent chuyên
  gia (Expert: `plumber`, `mold_specialist`, `ProductAgent`, `MarketingAgent`). Vai trò khai báo ở `AgentSpec.role`.
- Mặc định (`MAHILO_EXAMPLE=all`) server nạp sẵn **mọi bộ agent mẫu** (dispatcher, team, devteam, research), nên mở lên là có đủ tab để thử.
- Tab có tin mới mà bạn chưa xem sẽ hiện số đếm. Nút **⊞ Song song** xếp mọi agent cạnh nhau để xem chúng nói chuyện.
- Cột phải **Luồng tin giữa agent** đọc `/messages`: thấy được `dispatcher → plumber`, `SalesAgent → ProductAgent`...
- Agent chưa kích hoạt có nút **Kích hoạt** (gọi `POST /agents/{name}/activate`).
- Lỗi gửi qua socket (vd `Error: dispatcher could not reply because the LLM call failed: ...` khi API LLM hết
  credit hay Ollama chưa chạy) hiện thành khung **màu cam**; kết nối vẫn giữ, gửi tin tiếp được ngay.
- Mất kết nối thì tự nối lại.

**Settings** (nút ⚙ góc phải): chọn nhà cung cấp LLM, model, base URL, API key, bộ agent, engine, policy... thay
vì sửa `.env`. Bấm **Lưu & khởi động lại**: lựa chọn được ghi vào `.env.local` và server khởi động lại ngay trong
cùng tiến trình (vài giây), các tab tự nối lại.

- Thứ tự ưu tiên: **Settings (`.env.local`) > biến môi trường > `.env` > mặc định trong code**. Cột bên phải mỗi
  dòng cho biết giá trị đang lấy từ đâu; nút **↺** bỏ lựa chọn ở Settings để quay về `.env`.
- `.env` vẫn là cấu hình mặc định của dự án; `.env.local` nằm trong `.gitignore`. Xoá nó là về lại mặc định.
- API key không bao giờ được gửi nguyên văn về trình duyệt (chỉ hiện dạng `AIza…1234`), để trống ô key là giữ nguyên.
- Nếu cấu hình mới không khởi động được (vd chọn `gemini` mà thiếu key), server **tạm chạy bằng `fake`** và hiện
  dòng báo lỗi màu cam trên đầu trang, để bạn vẫn vào Settings sửa lại được.
- `PORT` và `MAHILO_DB` cố ý không có trên Settings (đổi lúc đang chạy sẽ làm chính trang web mất kết nối).
- **Ai được đổi cấu hình:** chỉ trình duyệt/trình gọi trên chính máy chạy server. Từ máy khác thì đặt `MAHILO_ADMIN_TOKEN` và gửi
  `Authorization: Bearer <token>`. Trang web lạ (Origin khác) không đổi được cấu hình kể cả khi gọi tới localhost.

## 1. Demo nhanh trong 1 terminal

Mục đích: xem toàn bộ luồng chạy ngay trong một tiến trình, không cần server.

```bash
sbt "bootstrap/runMain mahilo.bootstrap.DemoMain"
# hoặc cho plumber chạy bằng LangGraph4j:
sbt "bootstrap/runMain mahilo.bootstrap.DemoMain --langgraph4j"
```

Kịch bản in ra: khách báo "toilet bị tắc" cho `dispatcher` → dispatcher gọi tool `chat_with_agent` gửi cho `plumber` → plumber xử lý hộp thư, gọi `contact_human` hỏi thợ → thợ trả lời "3h chiều" → plumber gửi lại dispatcher → dispatcher báo khách.

"Bộ não" ở đây là `DemoBrain`, một LLM giả lập theo kịch bản, nên không cần mạng hay API key.

---

## 2. Ví dụ Dispatcher ↔ Plumber: server + client cho từng agent

Cách này giống hệt bản Python gốc: chạy server trước, rồi mỗi agent có một người (một terminal) nối vào.

**Bước 1: chạy server** (terminal 1)

```bash
MAHILO_LLM=scripted sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
```

Đợi đến khi thấy:

```
Ví dụ: dispatcher  •  agent: dispatcher, plumber, mold_specialist  •  active: dispatcher
HTTP: http://0.0.0.0:8000/  •  WebSocket: ws://localhost:8000/ws/<agent>  •  CLI: scripts/mahilo-connect.sh --agent-name <agent>
Mahilo-Scala đang chạy. Ctrl+C để dừng.
```

`MAHILO_LLM=scripted` dùng bộ não giả lập. Bỏ biến này đi và đặt `OPENAI_API_KEY` để dùng GPT thật (xem [mục 4](#4-dùng-llm-thật)).

**Bước 2: khách hàng nối vào dispatcher** (terminal 2)

```bash
scripts/mahilo-connect.sh --agent-name dispatcher
```

Lần đầu script gọi sbt để build CLI (khoảng 30 giây), các lần sau chạy ngay. Gõ `sbt "cli/run connect --agent-name dispatcher"` cũng được, nhưng mỗi terminal sẽ mở thêm một sbt.

**Bước 3: thợ sửa ống nước nối vào plumber** (terminal 3)

```bash
scripts/mahilo-connect.sh --agent-name plumber
```

**Bước 4: trò chuyện**

Kết quả thật khi chạy với `MAHILO_LLM=scripted`:

Terminal 2 (khách, agent `dispatcher`):

```
Enter message for dispatcher (or 'quit' to exit): Toilet nhà tôi bị tắc

dispatcher: Mình đã liên hệ thợ sửa ống nước, sẽ báo lại bạn ngay khi có phản hồi.

dispatcher: Cập nhật từ thợ: Plumber says: Chiều nay 3h tôi đến được
```

Terminal 3 (thợ, agent `plumber`):

```
plumber: Điều phối viên hỏi: Customer reports: Toilet nhà tôi bị tắc. When can you come?

Enter message for plumber (or 'quit' to exit): Chiều nay 3h tôi đến được

plumber: Đã chuyển lời của anh cho điều phối viên.
```

Thứ tự: khách gõ ở terminal 2 → dispatcher gọi `chat_with_agent(plumber)` → plumber được kích hoạt, xử lý hộp thư, gọi `contact_human` → câu hỏi hiện ở terminal 3 → thợ trả lời → plumber gửi lại dispatcher → dispatcher dùng `contact_human` báo khách ở terminal 2.

Gõ `quit` để thoát.

Ghi chú:
- Lúc đầu chỉ `dispatcher` active. Nếu thợ gõ tin cho `plumber` trước khi agent này được kích hoạt thì sẽ nhận `Agent plumber is not active.` (vẫn nối được, chỉ là chưa chat được). Agent được kích hoạt tự động khi có agent khác nhắn cho nó, hoặc bằng `curl -X POST localhost:8000/agents/plumber/activate`.
- Nếu API LLM báo lỗi (hết credit, sai API key, quá tải...), bạn nhận `Error: <agent> could not reply because the LLM call failed: <lý do>`, server ghi dòng `[chat] ...` ra log. Kết nối vẫn mở và agent giữ nguyên lịch sử trước đó, nên sửa xong (nạp tiền, đổi key) thì gõ lại tin là chạy tiếp, không cần nối lại. Qua REST, `POST /chat/<agent>` trả `502` kèm `{"error": ...}`.
- `--url http://host:port` để nối tới server khác. `--json` gửi tin dạng chuỗi JSON (có dấu nháy), giống hệt client Python `mahilo connect`.

---

## 3. Ví dụ Team of Agents: 3 agent, 3 engine

Bản port của `examples/team_of_agents` trong Mahilo Python:

| Agent | Vai trò | Engine (bản Python) | Engine (bản Scala) |
|---|---|---|---|
| `SalesAgent` | nói chuyện trực tiếp với người dùng, có dữ liệu cuộc gọi và nguồn lead | `BaseAgent` | engine gốc (`ToolLoopEngine`) |
| `MarketingAgent` | lên kế hoạch nội dung | `LangGraphAgent` | **LangGraph4j** (`LangGraph4jEngine`) |
| `ProductAgent` | phân tích yêu cầu tính năng, output có cấu trúc `FeatureAnalysis` | `PydanticAIAgent` | **PydanticAI** (service Python riêng, gọi qua REST) |

Cả ba được bật sẵn khi khởi động, giống `control_plane.py`.

**Bước 1: chạy service PydanticAI** (terminal 1)

```bash
cd engines/pydanticai-engine && . .venv/bin/activate
PYDANTICAI_MODEL=demo uvicorn mahilo_pydanticai.app:app --port 8001
```

`PYDANTICAI_MODEL=demo` dùng `FunctionModel` giả lập của PydanticAI. Đổi thành `openai:gpt-4o-mini` (kèm `OPENAI_API_KEY`) để dùng model thật.

**Bước 2: chạy server với ví dụ `team`** (terminal 2)

```bash
MAHILO_EXAMPLE=team MAHILO_LLM=scripted MAHILO_PYDANTICAI_URL=http://localhost:8001 \
  sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
```

Đợi dòng `Ví dụ: team • agent: ProductAgent, MarketingAgent, SalesAgent • active: ProductAgent, MarketingAgent, SalesAgent`.

Không đặt `MAHILO_PYDANTICAI_URL` thì server vẫn chạy, in cảnh báo, và ProductAgent tạm dùng engine gốc.

**Bước 3: mở client cho SalesAgent và MarketingAgent** (terminal 3 và 4)

```bash
scripts/mahilo-connect.sh --agent-name SalesAgent
scripts/mahilo-connect.sh --agent-name MarketingAgent
```

(Có thể mở thêm terminal 5 cho `ProductAgent` nếu muốn đóng vai product manager.)

**Kịch bản A: Sales hỏi Product** (gõ ở terminal SalesAgent)

```
Enter message for SalesAgent (or 'quit' to exit): Phân tích các cuộc gọi bán hàng gần đây giúp mình

SalesAgent: Kết quả phân tích: I've analyzed last month's calls. 40 percent of all enterprise customers
are interested in an integration with mahilo. Bạn có muốn mình hỏi ProductAgent về tình trạng tính năng
mahilo integration không?

Enter message for SalesAgent (or 'quit' to exit): Ok, hỏi product đi

SalesAgent: Mình đã hỏi ProductAgent, sẽ báo lại khi có trả lời.

SalesAgent: ProductAgent trả lời: [PydanticAI] Based on analysis, mahilo integration is in our Q3 roadmap,
coming in a few months.
```

Phía sau: SalesAgent gọi tool `collect_feature_feedback`, rồi `chat_with_agent(ProductAgent)`. ProductAgent nhận tin trong hộp thư; Mahilo-Scala gửi lượt này sang service Python (`POST /v1/turns`). PydanticAI gọi tool `analyze_feature_request` qua callback về Mahilo, trả lời SalesAgent bằng `chat_with_agent`, rồi kết thúc lượt bằng output có cấu trúc `FeatureAnalysis`. SalesAgent nhận tin, dùng `contact_human` để báo bạn.

Ở terminal 1 (Python) bạn thấy `POST /v1/turns HTTP/1.1 200 OK`.

**Kịch bản B: Marketing hỏi Sales** (gõ ở terminal MarketingAgent)

```
Enter message for MarketingAgent (or 'quit' to exit): Sắp có tính năng mới, lên kế hoạch nội dung giúp mình

MarketingAgent: Mình đã lên lịch nội dung (tháng 1: Multi-Agent Capabilities, tháng 2: Integrations)
và đang hỏi SalesAgent kênh nào nhiều lead.

MarketingAgent: Đề xuất: đẩy lịch nội dung trên kênh mà SalesAgent báo. Chi tiết: Lead sources:
We've been getting more leads from Reddit lately.
```

Phía sau: MarketingAgent chạy trong `StateGraph` của LangGraph4j (agent ⇄ tools), gọi `research_trending_topics`, `generate_content_calendar`, rồi `chat_with_agent(SalesAgent, "Which channels have brought in more leads?")`. SalesAgent chạy `analyze_lead_sources` và trả lời. MarketingAgent nhận được thì gửi đề xuất cho bạn.

**Bước 4: xem lại toàn bộ tin giữa các agent**

```bash
curl -s localhost:8000/messages | python3 -m json.tool
```

Bạn sẽ thấy 4 tin, tất cả `processed`: Sales→Product, Product→Sales, Marketing→Sales, Sales→Marketing.

> Với `MAHILO_LLM=scripted`, các câu trả lời đến từ `TeamBrain.scala` (bộ não theo kịch bản). Nó nhận diện các từ khoá như "cuộc gọi"/"call", "product", "insight". Muốn trò chuyện tự do thì dùng LLM thật (mục 4): prompt của từng agent được giữ nguyên từ bản Python.

---

## 3b. Dev team: tác giả + 3 reviewer review code

Tình huống thật: mỗi người trong team code cùng một AI khác nhau (Claude, ChatGPT, Gemini). Code AI viết vẫn phải
qua review của đồng đội, và vòng "push PR → chờ comment → tải review về cho AI đọc → sửa → push lại" tốn rất nhiều
thao tác tay. Bộ agent `devteam` để các agent tự làm vòng đó qua Mahilo:

| Agent | Vai trò | Soi gì | Biến chọn LLM riêng |
|-------|---------|--------|---------------------|
| `Author` (xanh dương) | tác giả | viết code, sửa theo review | `MAHILO_DEVTEAM_AUTHOR_LLM` |
| `BugReviewer` (xanh lá) | reviewer | bug, edge case (rỗng, NaN), rò rỉ tài nguyên, giá trị trả về sai | `MAHILO_DEVTEAM_BUGS_LLM` |
| `DesignReviewer` (xanh lá) | reviewer | clean code: đặt tên, một trách nhiệm, bất biến, mỗi type một file | `MAHILO_DEVTEAM_DESIGN_LLM` |
| `SecurityReviewer` (xanh lá) | reviewer | SQL injection, validate input, test cho đường rủi ro | `MAHILO_DEVTEAM_SECURITY_LLM` |

```
người dùng ─► Author ─submit_code─► [bảng review: v1]
              Author ─chat_with_agent─► BugReviewer, DesignReviewer, SecurityReviewer
reviewer ─get_code─► đọc v1 ─post_review─► APPROVE / REQUEST_CHANGES ─chat_with_agent─► Author
Author ─review_status─► còn chờ ai? ai yêu cầu sửa?
       ├─ có người yêu cầu sửa ─► sửa hết ─submit_code v2─► nhờ cả ba review lại ... (lặp)
       └─ cả ba approve       ─► contact_human: "xong, sẵn sàng merge"
```

**Chạy (không cần API key):**

```bash
MAHILO_EXAMPLE=devteam MAHILO_LLM=fake sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
# mở http://localhost:8000/ui/?split=1  (4 tab xem song song)
```

Nhắn vào tab **Author**: `Viết app quản lý sinh viên rồi nhờ team review`. Mỗi lần Author viết xong một phiên bản
(`submit_code`), tab Author hiện tin "📝 Đã viết StudentApp vN", bấm vào để mở **PR view** (hoặc nút **⟨/⟩ Code review**
trên thanh trên cùng). PR view giống tab "Files changed" của GitHub: code có số dòng, diff với bản trước (đỏ = xoá,
xanh = thêm, nút **Xem toàn bộ code** để xem cả file), và comment của reviewer hiện ngay dưới dòng nó nói tới. Reviewer
đọc code qua `get_code` (có số dòng) và bắt đầu mỗi comment bằng `[L12]` hay `[L12-14]` để gắn vào dòng đó.

Bảng **Code review** ở cột phải hiện kết luận của từng reviewer theo từng phiên bản (✓ approve, ✗ yêu cầu sửa). Tin giữa
các agent hiện ngay trong tab của người gửi (→) và người nhận (←).

Với LLM giả lập (`DevTeamScript.scala`), kịch bản đi qua 3 phiên bản:

| Bản | Lỗi | BugReviewer | DesignReviewer | SecurityReviewer |
|-----|-----|:---:|:---:|:---:|
| v1 | SQL ghép chuỗi (injection), `top(n)` sắp tăng dần, NaN khi bảng rỗng, không đóng Statement, `println`, `var` + `:+` | ✗ | ✗ | ✗ |
| v2 | sửa gần hết nhưng `delete()` viết `executeUpdate() > 1` (luôn false), validate bằng `require`, sort cả bảng trong RAM | ✗ | ✗ | ✓ (góp ý: escape `%` trong LIKE) |
| v3 | `== 1`, `Either`, `ORDER BY ... LIMIT`, escape LIKE, thêm test | ✓ | ✓ | ✓ |

Mỗi lượt giả lập "suy nghĩ" 1,2 giây để kịp theo dõi trên giao diện; đổi bằng `MAHILO_DEVTEAM_FAKE_DELAY_MS` (0 = chạy ngay).

**Mỗi thành viên một LLM.** Đặt trong `.env` hoặc trang Settings (nhóm *Dev team*), dạng `provider[:model]`; bỏ trống
thì dùng `MAHILO_LLM`:

```bash
MAHILO_EXAMPLE=devteam
MAHILO_LLM=gemini                           # mặc định cho ai không đặt riêng
MAHILO_DEVTEAM_AUTHOR_LLM=anthropic         # tác giả dùng Claude
MAHILO_DEVTEAM_BUGS_LLM=openai:gpt-4o-mini  # BugReviewer dùng ChatGPT
MAHILO_DEVTEAM_DESIGN_LLM=gemini            # DesignReviewer dùng Gemini
MAHILO_DEVTEAM_SECURITY_LLM=ollama:qwen2.5:7b
```

Mỗi provider cần key của nó (`ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `GEMINI_API_KEY`). Tab của từng agent ghi LLM nó
đang dùng. Với LLM thật, code và review do model viết thật; bảng review và các tool (`submit_code`, `review_status`,
`get_code`, `post_review`) giữ nguyên. Xem nhanh trạng thái bằng REST: `curl -s localhost:8000/api/devteam/review`.

## 3c. Hội đồng nghiên cứu liên ngành: từ lý thuyết đến sản phẩm

Dùng Mahilo để biến một hướng nghiên cứu **đã có lý thuyết nhưng chưa có sản phẩm** thành hồ sơ làm được ngay.
Bảy agent tranh luận qua nhiều vòng và kết thúc bằng một **hồ sơ sản phẩm** đã được cả hội đồng ký duyệt.
Thiết kế đầy đủ và các kịch bản khác: [scenarios.md](scenarios.md), mục 3.1.

| Agent | Vai trò | Góc nhìn | Biến chọn LLM riêng |
|-------|---------|----------|---------------------|
| `PI` (xanh dương) | chủ nhiệm đề tài | điều phối các vòng, báo người dùng | `MAHILO_RESEARCH_PI_LLM` |
| `Physicist` | chuyên gia | cân bằng năng lượng, bậc độ lớn, giới hạn lý thuyết | `MAHILO_RESEARCH_PHYSICIST_LLM` |
| `Chemist` | chuyên gia | vật liệu, tổng hợp, độ bền, an toàn, giá nguyên liệu | `MAHILO_RESEARCH_CHEMIST_LLM` |
| `Astronomer` | chuyên gia | khí quyển, bức xạ, quan sát, dữ liệu thiên văn công khai | `MAHILO_RESEARCH_ASTRONOMER_LLM` |
| `ComputerScientist` | chuyên gia | mô phỏng, dữ liệu, phần cứng nhúng, phần mềm | `MAHILO_RESEARCH_CS_LLM` |
| `Skeptic` | phản biện | giả định ngầm, thiếu đối chứng, prior art, không kiểm chứng được | `MAHILO_RESEARCH_SKEPTIC_LLM` |
| `Engineer` | kỹ sư sản phẩm | MVP, vật tư, kế hoạch thí nghiệm, rủi ro, TRL | `MAHILO_RESEARCH_ENGINEER_LLM` |

```
người dùng ─► PI ─open_topic─► [bảng nghiên cứu: quan điểm]
PI ─► Physicist, Chemist, Astronomer, ComputerScientist ─read_board, post_contribution─► PI
PI ─board_status─► phản biện ─► Skeptic ─► PI ─► phản hồi ─► 4 ngành ─► PI
PI ─► Engineer ─submit_artifact v1─► PI ─► ký duyệt ─► 4 ngành + Skeptic ─sign_off─► PI
       ├─ có OBJECT ─► Engineer sửa ─► v2 ─► ký lại ... (lặp)
       └─ tất cả APPROVE ─► contact_human: tóm tắt hồ sơ
```

Bảng nghiên cứu (`ResearchBoard`) tự chuyển giai đoạn khi đủ người nộp, nên điều kiện dừng nằm trong code chứ không
nằm trong prompt: `board_status` luôn trả một dòng `NEXT:` nói PI phải nhờ ai làm gì. Chuyên gia chỉ được nhắn PI.
Hồ sơ cuối luôn có 8 mục: mục tiêu, giả thuyết kiểm chứng được với ngưỡng khoá trước, thiết kế mẫu thử, vật tư và chi phí,
kế hoạch theo tuần, phần mềm và dữ liệu, rủi ro, TRL.

**Chạy (không cần API key):**

```bash
MAHILO_EXAMPLE=research MAHILO_LLM=fake sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
# mở http://localhost:8000/ui/
```

Nhắn vào tab **PI**: `Làm mát bức xạ thụ động ban ngày cho mái nhà ở TP.HCM có làm thành sản phẩm được không?`.
Bảng **Hội đồng nghiên cứu** ở cột phải hiện giai đoạn và ai đã nộp gì (✓ đã nộp, ✗ OBJECT, … đang chờ). Nút
**⚛ Hội đồng** (hoặc *Xem tranh luận & hồ sơ*) mở khung giữa: tab *Tranh luận* theo từng giai đoạn, tab *Hồ sơ vN* có
chữ ký của từng người và nút diff với bản trước. Mỗi bản hồ sơ cũng hiện thành một tin trong tab Engineer, bấm để mở.

Với LLM giả lập (`ResearchScript.scala`), đề tài là **làm mát bức xạ thụ động ban ngày (PDRC) bằng sơn BaSO₄ ở khí hậu
nhiệt đới ẩm**: Physicist tính cân bằng công suất, Chemist chọn công thức sơn, Astronomer đưa vào cửa sổ khí quyển 8–13 µm
và cảm biến nhìn thiên đỉnh, ComputerScientist đề xuất bản sao số và bộ ghi ESP32. Skeptic chỉ ra 5 lỗ hổng, mỗi ngành
sửa luận điểm. Hồ sơ v1 bị Chemist (thiếu đo phổ phản xạ) và Skeptic (tiêu chí chưa khoá trước, thiếu hộp lặp) OBJECT,
v2 được cả 5 người APPROVE. Mỗi lượt giả lập "suy nghĩ" 1,2 giây; đổi bằng `MAHILO_RESEARCH_FAKE_DELAY_MS`.

**Mỗi thành viên một LLM** để góc nhìn thật sự độc lập (trang Settings, nhóm *Hội đồng nghiên cứu*, hoặc `.env`):

```bash
MAHILO_EXAMPLE=research
MAHILO_LLM=gemini                               # mặc định cho ai không đặt riêng
MAHILO_RESEARCH_PHYSICIST_LLM=anthropic
MAHILO_RESEARCH_CHEMIST_LLM=openai:gpt-4o-mini
MAHILO_RESEARCH_SKEPTIC_LLM=anthropic           # người phản biện nên dùng model mạnh nhất
```

Với LLM thật, người dùng nhắn PI bất kỳ hướng nghiên cứu nào; tool và bảng giữ nguyên. Xem nhanh trạng thái bằng REST:
`curl -s localhost:8000/api/research/board`.

## 3d. Hội đồng thẩm định tính mới: Mahilo có đủ mới để qua Q1 không

Mười ba agent tranh luận nhiều vòng xem **chính Mahilo** có giải quyết vấn đề gì mới không, trùng với công trình nào,
và cần gì để qua phản biện một tạp chí Q1. Sản phẩm là một **hồ sơ bằng chứng**: tuyên bố tính mới, ma trận đe doạ
(tuyên bố × công trình gần nhất), đóng góp nên chiếm, thiết kế đánh giá đo được, thực nghiệm còn thiếu, bất đồng còn lại.

| Agent | Vai | Biến chọn LLM riêng |
|-------|-----|---------------------|
| `Chair` | chủ tịch, điều phối, không tranh luận | `MAHILO_NOVELTY_CHAIR_LLM` |
| `MasResearcher` | hệ đa agent cổ điển và LLM | `MAHILO_NOVELTY_MAS_LLM` |
| `HitlExpert` | HCI, human-in-the-loop, adjustable autonomy | `MAHILO_NOVELTY_HITL_LLM` |
| `CscwResearcher` | CSCW, phối hợp nhiều chủ thể, uỷ quyền | `MAHILO_NOVELTY_CSCW_LLM` |
| `SoftwareArchitect` | bản Scala thực sự làm gì, đâu là đóng góp, đâu là kỹ thuật | `MAHILO_NOVELTY_ARCH_LLM` |
| `ProtocolExpert` | MCP, A2A; bảo vệ rồi thẩm định luận điểm "control plane" của Perplexity | `MAHILO_NOVELTY_PROTO_LLM` |
| `NoveltyScout` | ánh xạ từng tuyên bố vào tài liệu, giao thức tìm kiếm có hệ thống | `MAHILO_NOVELTY_SCOUT_LLM` |
| `EvalDesigner` | giả thuyết, baseline, chỉ số, cỡ mẫu | `MAHILO_NOVELTY_EVAL_LLM` |
| `Practitioner` | triển khai thật, chi phí, độ trễ | `MAHILO_NOVELTY_PRACT_LLM` |
| `Ethicist` | trách nhiệm giải trình, quyền riêng tư, giám sát của người | `MAHILO_NOVELTY_ETHICS_LLM` |
| `ReviewerTwo` (phản biện) | reviewer Q1 khó tính, mặc định reject | `MAHILO_NOVELTY_R2_LLM` |
| `PriorArtHunter` (phản biện) | cố chứng minh ý tưởng đã có (Electric Elves, AutoGen, Virtual Lab...) | `MAHILO_NOVELTY_PRIOR_LLM` |
| `Writer` | viết hồ sơ bằng chứng | `MAHILO_NOVELTY_WRITER_LLM` |

```
người dùng ─► Chair ─open_inquiry─► quan điểm (9 chuyên gia)
  ─► phản biện vòng 1 (ReviewerTwo, PriorArtHunter) ─► phản hồi vòng 1 (9 chuyên gia)
  ─► phản biện vòng 2 ─► phản hồi vòng 2 ─► Writer viết hồ sơ ─► 11 người ký
       ├─ còn OBJECT và chưa quá MAHILO_NOVELTY_MAX_VERSIONS bản ─► Writer sửa ─► ký lại
       └─ xong ─► Chair ─contact_human─► người dùng (đồng thuận, hoặc ghi rõ bất đồng)
```

Khác hội đồng nghiên cứu ở mục 3c:

- **Gói bằng chứng** (`modules/bootstrap/src/main/resources/novelty/evidence-pack.md`) đi kèm `read_board`: Mahilo gốc và
  bản Scala làm gì, hai giả thuyết về tính mới (của Perplexity và của bản tổng quan tài liệu), 17 nhóm công trình đã kiểm
  nguồn. Agent trích gì ngoài gói phải ghi `[from memory, unverified]`. Đổi gói bằng `MAHILO_NOVELTY_EVIDENCE=<file>`.
- **Nhiều vòng phản biện** (`MAHILO_NOVELTY_ROUNDS`, mặc định 2) và **hai** người phản biện.
- **Chỉ người nộp cuối** của mỗi giai đoạn nhắn Chair, nên mỗi giai đoạn Chair chỉ bị đánh thức một lần. Tiết kiệm lượt
  gọi LLM, quan trọng với gói miễn phí.
- Hết số bản hồ sơ mà vẫn có người OBJECT thì hội đồng **kết thúc và ghi nhận bất đồng**, không ép đồng thuận.
- Biên bản đầy đủ: `curl -s localhost:8000/api/novelty/transcript.md`.

**Chạy với Gemini miễn phí.** Gói miễn phí giới hạn khoảng **20 lượt gọi mỗi ngày cho mỗi model**, mà một cuộc thẩm định
2 vòng cần khoảng 150–250 lượt. Vì vậy hãy chia thành viên cho nhiều model và khai model dự phòng:

```bash
MAHILO_EXAMPLE=novelty
MAHILO_LLM=gemini
GEMINI_API_KEY=...
MAHILO_DELIVERY_WORKERS=13            # 13 agent "suy nghĩ" song song thay vì lần lượt
MAHILO_LLM_MIN_INTERVAL_MS=4000       # mỗi model tối đa 15 lượt/phút
MAHILO_LLM_FALLBACK_MODELS=gemini-3-flash-preview,gemini-3.5-flash,gemini-3.5-flash-lite,gemini-flash-lite-latest,gemini-3.1-flash-lite
MAHILO_NOVELTY_R2_LLM=gemini:gemini-3-flash-preview     # người phản biện dùng model mạnh nhất
MAHILO_NOVELTY_ARCH_LLM=gemini:gemini-3.5-flash-lite
# ... các ghế khác tương tự
```

Adapter tự thử lại khi gặp 429/503 (chờ theo `retryDelay` của Gemini), model nào báo hết quota ngày thì bỏ qua và chuyển
sang model dự phòng kế tiếp. Nhãn trên tab là model **được gán**; model thực sự trả lời (khi phải dự phòng) được ghi trong
log server (`↪ LLM HTTP 429 (...): chuyển sang ...`).

Với `MAHILO_LLM=fake`, hội đồng chạy hết luồng nhưng mọi nội dung đều bắt đầu bằng
`[GIẢ LẬP · không phải tranh luận thật]`: tranh luận về tính mới mà soạn sẵn thì không chứng minh được gì, nên bộ não giả
lập chỉ dùng để thử luồng.

---

## 4. Dùng LLM thật

Cả hai ví dụ đều chạy được với LLM thật. Chỉ cần đổi biến môi trường (hoặc file `.env`) của server, không phải sửa code.

**Claude** (adapter `AnthropicLlmClient`, module `adapter-llm-anthropic`, dùng SDK Java chính thức của Anthropic):

```bash
# trong .env:  MAHILO_LLM=anthropic  và  ANTHROPIC_API_KEY=sk-ant-...
sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
```

Dòng khởi động sẽ in `LLM: anthropic (claude-opus-5-5)`. Mặc định là Claude Opus 5.5. Đổi `MAHILO_LLM_MODEL=claude-sonnet-5-5` hoặc `claude-haiku-5-5` nếu muốn rẻ và nhanh hơn. Một số điểm adapter tự lo cho bạn:
- Claude luôn "suy nghĩ" (adaptive thinking). Trong vòng lặp tool, block `thinking` được gửi lại nguyên văn để Claude không mất mạch suy luận. Domain không cần biết đến nó.
- `MAHILO_LLM_EFFORT` = `low` | `medium` | `high` | `xhigh` | `max` chỉnh độ kỹ khi suy nghĩ (bỏ trống thì Opus 5.5 dùng `medium`). Agent đơn giản dùng `low` cho nhanh, việc khó dùng `high`.
- Khi Claude từ chối một yêu cầu vì bộ lọc an toàn, server Anthropic tự thử lại bằng model dự phòng (`MAHILO_LLM_FALLBACKS=true`, mặc định). Nếu vẫn bị từ chối, agent nhận câu "Xin lỗi, Claude đã từ chối yêu cầu này" thay vì lỗi.
- Không gửi `temperature` (các model Claude hiện tại không nhận tham số này).

Với ví dụ team, MarketingAgent (LangGraph4j) tự dùng Claude qua `ChatModelFromLlmClient`. ProductAgent (PydanticAI) thì chạy service Python với `PYDANTICAI_MODEL=anthropic:claude-opus-5-5` và `ANTHROPIC_API_KEY` (cài thêm `pip install -e ".[anthropic]"`).

**OpenAI** (adapter `OpenAiCompatibleLlmClient`, gọi thẳng REST):

```bash
export OPENAI_API_KEY=sk-...
MAHILO_LLM_MODEL=gpt-4o-mini sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
```

**Qua LangChain4j** (adapter `LangChain4jLlmClient`, kết quả như nhau nhưng đi qua thư viện LangChain4j):

```bash
MAHILO_LLM=langchain4j OPENAI_API_KEY=sk-... sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
```

**Ollama, Gemini** (miễn phí): xem [mục 4a](#4a-llm-miễn-phí-không-cần-thẻ).

**vLLM / LM Studio / OpenRouter** (mọi server có API kiểu OpenAI):

```bash
MAHILO_LLM=openai MAHILO_LLM_BASE_URL=http://localhost:1234/v1 MAHILO_LLM_MODEL=<tên-model> OPENAI_API_KEY=<key-hoặc-chuỗi-bất-kỳ> \
  sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
```

Model phải hỗ trợ tool calling.

**Team of Agents với model thật**: thêm `MAHILO_EXAMPLE=team`. MarketingAgent (LangGraph4j) tự dùng cùng model (Claude qua `ChatModelFromLlmClient`, GPT qua LangChain4j). Với ProductAgent, chạy service Python với `PYDANTICAI_MODEL=openai:gpt-4o-mini` (cần `pip install -e ".[openai]"`).

Tất cả biến môi trường của server:

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `MAHILO_EXAMPLE` | `all` | bộ agent: `all` (tất cả), `dispatcher`, `team`, `devteam` hoặc `research` |
| `MAHILO_LLM` | `openai` | `anthropic` (Claude), `openai`, `langchain4j`, `ollama`, `gemini`, hoặc `fake` / `scripted` (giả lập) |
| `MAHILO_ENGINE` | `native` | engine mặc định của ví dụ dispatcher: `native` hoặc `langgraph4j` |
| `OPENAI_API_KEY` | | key cho `openai`/`langchain4j` |
| `ANTHROPIC_API_KEY` | | key cho `anthropic` |
| `GEMINI_API_KEY` | | key cho `gemini` (miễn phí ở https://aistudio.google.com/apikey) |
| `MAHILO_LLM_MODEL` | `claude-opus-5-5` / `gpt-4o-mini` / `qwen2.5:3b` (ollama) / `gemini-flash-latest` | tên model |
| `MAHILO_LLM_EFFORT` | (mặc định của model) | chỉ cho `anthropic`: `low` … `max` |
| `MAHILO_LLM_FALLBACKS` | `true` | chỉ cho `anthropic`: tự thử model dự phòng khi bị từ chối |
| `MAHILO_LLM_BASE_URL` | theo provider (`https://api.openai.com/v1`, `http://localhost:11434/v1`...) | đổi để dùng vLLM, LM Studio, Ollama ở máy khác... |
| `MAHILO_DB` | `mahilo.db` | file SQLite |
| `MAHILO_SECRET_KEY` | | bật ký HMAC cho tin giữa các agent |
| `MAHILO_POLICIES` | | policy bật sẵn, vd `anti_loop,message_length` |
| `PORT` | `8000` | cổng HTTP/WebSocket |
| `MAHILO_PYDANTICAI_URL` | | URL service PydanticAI, vd `http://localhost:8001` |
| `MAHILO_PYDANTICAI_AGENTS` | `plumber` / `ProductAgent` | agent nào chạy bằng PydanticAI (phân tách bằng dấu phẩy) |
| `MAHILO_PUBLIC_URL` | `http://localhost:PORT` | URL mà service PydanticAI dùng để gọi ngược về Mahilo |
| `MAHILO_ENV_FILE` | `.env` | file cấu hình đọc khi khởi động (chỉ đặt bằng biến môi trường thật) |

---

## 4a. LLM miễn phí, không cần thẻ

Chưa có thẻ thanh toán cho Claude hay OpenAI vẫn chạy được Mahilo. Chọn một trong ba cách, chỉ cần sửa dòng `MAHILO_LLM` trong `.env`:

| `MAHILO_LLM` | Là gì | Cần gì | Hợp với |
|---|---|---|---|
| `fake` | "Bộ não" giả lập theo kịch bản (`DemoBrain`, `TeamBrain`). Đây chính là `scripted`, chỉ đổi tên cho dễ nhớ | Không gì cả: không key, không mạng | Học luồng code, đặt breakpoint, demo offline. Chỉ hiểu vài câu mẫu |
| `ollama` | Model AI thật chạy ngay trên máy bạn qua [Ollama](https://ollama.com) | Máy RAM ≥ 8 GB, tải model ~2 GB một lần | Trò chuyện tự do, không giới hạn, không gửi dữ liệu ra ngoài |
| `gemini` | Google Gemini qua endpoint kiểu OpenAI, gói miễn phí | Tài khoản Google, key miễn phí (không cần thẻ) | Model mạnh hơn, máy yếu vẫn chạy. Gói miễn phí giới hạn số lượt gọi mỗi phút/ngày |

> **Vì sao không dùng GPT-1 / GPT-2?** Mahilo cần một model *chat* biết **gọi tool** (function calling): agent phải tự quyết định gọi `chat_with_agent` hay `contact_human` và trả về JSON đúng dạng. GPT-1/GPT-2 (2018–2019) chỉ là model "đoán chữ tiếp theo", chưa được huấn luyện để hội thoại hay gọi tool, nên sẽ sinh chữ lộn xộn và không bao giờ gọi tool được. GPT-3/GPT-4 thì không mở mã nguồn, chỉ dùng được qua API trả phí của OpenAI. Các model mở nhỏ như **Qwen 2.5 (3B)** hay **Llama 3.2 (3B)** cũng là transformer, nhẹ cỡ GPT-2 lớn, nhưng đã được huấn luyện để chat và gọi tool, nên là lựa chọn "transformer đơn giản" hợp lý nhất.

### Cách 1: `fake` (giả lập, chạy ngay)

```bash
# trong .env
MAHILO_LLM=fake
```

Rồi chạy server như [mục 2](#2-ví-dụ-dispatcher--plumber-server--client-cho-từng-agent). Thử: `curl -X POST localhost:8000/chat/dispatcher -d 'Toilet nhà tôi bị tắc'`.

### Cách 2: `ollama` (model thật trên máy)

1. Cài Ollama:
   - **Windows / macOS**: tải bộ cài ở https://ollama.com/download và cài như phần mềm thường. Ollama tự chạy nền (biểu tượng con lạc đà ở khay hệ thống / thanh menu).
   - **Linux**: `curl -fsSL https://ollama.com/install.sh | sh`
2. Tải model (một lần, ~2 GB). Mở PowerShell (Windows) hoặc Terminal (macOS):
   ```bash
   ollama pull qwen2.5:3b
   ollama run qwen2.5:3b "xin chào"   # thử nhanh, Ctrl+D để thoát
   ```
3. Sửa `.env`:
   ```bash
   MAHILO_LLM=ollama
   MAHILO_LLM_MODEL=qwen2.5:3b
   ```
   Không cần key. URL mặc định là `http://localhost:11434/v1`; Ollama chạy ở máy khác thì thêm `MAHILO_LLM_BASE_URL=http://<ip>:11434/v1`.
4. Chạy server: `sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"`. Dòng khởi động in `LLM: ollama (qwen2.5:3b)`.

Chọn model theo máy (chỉ dùng model có nhãn **tools** trên ollama.com):

| Model | Dung lượng | Ghi chú |
|---|---|---|
| `qwen2.5:3b` (mặc định) | ~2 GB | Nhỏ nhất mà vẫn gọi tool ổn, hiểu tiếng Việt khá |
| `llama3.2:3b` | ~2 GB | Tương đương, tiếng Anh tốt hơn tiếng Việt |
| `qwen2.5:7b` / `qwen3` | ~5 GB | Gọi tool chính xác hơn hẳn, cần RAM ≥ 16 GB |
| `qwen2.5:0.5b` | ~400 MB | Chỉ để thử máy có chạy không; hay gọi sai tool |

Model nhỏ đôi khi trả lời thay vì gọi tool, hoặc lặp lại câu hỏi. Đó là giới hạn của model, không phải lỗi Mahilo; bật `MAHILO_POLICIES=anti_loop` để chặn vòng lặp giữa các agent.

### Cách 3: `gemini` (gói miễn phí của Google)

1. Vào https://aistudio.google.com/apikey, đăng nhập Google, bấm **Create API key**. Không cần thẻ.
2. Sửa `.env`:
   ```bash
   MAHILO_LLM=gemini
   GEMINI_API_KEY=AIza...
   MAHILO_LLM_MODEL=gemini-flash-latest
   ```
3. Chạy server như trên. Gặp `LLM HTTP 429` là đã chạm giới hạn của gói miễn phí. Adapter tự đợi rồi thử lại; nếu là
   giới hạn theo ngày (khoảng 20 lượt mỗi model ở gói miễn phí) thì khai `MAHILO_LLM_FALLBACK_MODELS` để chuyển model, xem mục 3d.
   Gemini 3 bắt gửi lại `thought_signature` của mỗi tool call; adapter tự nhớ và gửi lại. Muốn đổi model, xem danh sách ở https://ai.google.dev/gemini-api/docs/models.

> Lưu ý: ở gói miễn phí, Google có thể dùng dữ liệu bạn gửi để cải thiện sản phẩm. Đừng gửi thông tin nhạy cảm.

### Dùng chung với LangGraph4j và ví dụ team

`ollama` và `gemini` đều đi qua cùng adapter `OpenAiCompatibleLlmClient` (cấu hình sẵn trong `OpenAiCompatiblePreset.scala`), nên `MAHILO_ENGINE=langgraph4j` và MarketingAgent của ví dụ team tự dùng cùng model đó qua LangChain4j. ProductAgent (PydanticAI) thì chạy service Python với `PYDANTICAI_MODEL=demo` (giả lập) hoặc trỏ vào Ollama qua API kiểu OpenAI: `PYDANTICAI_MODEL=openai:qwen2.5:3b OPENAI_BASE_URL=http://localhost:11434/v1 OPENAI_API_KEY=ollama` (cần `pip install -e ".[openai]"`).

---

## 5. Gọi bằng REST thay cho CLI

Hữu ích khi viết script hoặc nối với frontend.

```bash
# danh sách agent và trạng thái
curl localhost:8000/agents

# kích hoạt một agent
curl -X POST localhost:8000/agents/plumber/activate

# chat trực tiếp (body là text thuần)
curl -X POST localhost:8000/chat/dispatcher -d 'Toilet nhà tôi bị tắc'
# → {"response":"...","activated_agents":["dispatcher","plumber"]}
```

Lưu ý: tin `contact_human` (agent chủ động nhắn cho người) chỉ đến qua WebSocket `ws://localhost:8000/ws/<agent>`, nên phía "người" vẫn cần một kết nối WebSocket: CLI, `websocat ws://localhost:8000/ws/plumber`, hoặc trình duyệt.

---

## 6. Quan sát hệ thống

| Endpoint | Cho biết gì |
|---|---|
| `GET /health` | server còn sống |
| `GET /messages?sender=&recipient=&start_time=&end_time=&limit=` | tin giữa các agent và trạng thái (`pending`, `processed`, `failed`) |
| `GET /conversations/{a}/{b}?limit=` | hội thoại giữa hai agent, cũ → mới |
| `GET /metrics?agent_id=` | bộ đếm: số tin gửi, nhận, retry, lời gọi tool... |
| `GET /policies` | các policy và trạng thái bật/tắt |
| `GET /policies/violations?limit=&policy_name=` | các lần vi phạm policy |

Ví dụ:

```bash
curl 'localhost:8000/messages?sender=SalesAgent'
curl localhost:8000/conversations/SalesAgent/ProductAgent
curl 'localhost:8000/metrics?agent_id=MarketingAgent'
```

---

## 7. Policy

Policy kiểm tra mỗi tin giữa các agent **trước khi** nó vào hàng đợi. Tin bị chặn thì agent gửi nhận ngay lý do trong kết quả tool.

Policy có sẵn: `anti_loop` (chặn hai agent lặp lại cùng một câu), `message_length`, `relevance` và `toxicity` (hai cái sau dùng LLM làm giám khảo).

**Bật lúc khởi động:**

```bash
MAHILO_POLICIES=anti_loop,message_length MAHILO_LLM=scripted sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
```

**Bật/tắt lúc đang chạy:**

```bash
curl -X POST localhost:8000/policies/message_length/enable
curl -X POST localhost:8000/policies/message_length/disable
curl localhost:8000/policies/violations
```

**Tự viết policy** (trong code, ví dụ ở `ServerMain` sau khi có `mahilo`):

```scala
import mahilo.domain.policy.{Policy, PolicyRule}

val noShouting = Policy(
  name = "no_shouting",
  description = "Không viết toàn chữ hoa",
  rule = PolicyRule.Heuristic((envelope, _) =>
    Option.when(envelope.payload.exists(_.isLetter) && envelope.payload == envelope.payload.toUpperCase)("Don't shout")),
  enabled = true
)
mahilo.admin.addPolicy(noShouting)
```

`Heuristic` trả `Some(lý do)` để chặn, `None` để cho qua. Muốn LLM chấm thì dùng `PolicyRule.NaturalLanguage("mô tả quy tắc")`. Xem test mẫu ở `ConversationFlowSpec`.

---

## 8. Tạo agent và tool của riêng bạn

Ví dụ: thêm một bộ agent "nhà hàng" với `waiter` và `chef`.

**Bước 1: khai báo agent và tool** ở `modules/bootstrap/src/main/scala/mahilo/bootstrap/templates/RestaurantTemplates.scala`:

```scala
package mahilo.bootstrap.templates

import cats.effect.IO
import mahilo.application.service.{AgentDefinition, CustomTool}
import mahilo.domain.AgentName
import mahilo.domain.agent.AgentSpec
import mahilo.domain.tool.{ToolParam, ToolSpec}

object RestaurantTemplates:
  val Waiter = AgentName("waiter")
  val Chef   = AgentName("chef")

  val waiter = AgentSpec(Waiter, "waiter",
    description = "You talk to guests, take orders and ask the chef about dishes.",
    shortDescription = "Talks to guests")

  val chef = AgentSpec(Chef, "chef",
    description = "You answer questions about dishes. Use check_stock before promising a dish.",
    shortDescription = "Knows the menu and the kitchen")

  // Tool = mô tả (ToolSpec, thuần) + hàm chạy (IO). Tham số đến dưới dạng Map[String, String].
  val checkStock = CustomTool(
    ToolSpec("check_stock", "Check if an ingredient is in stock", List(ToolParam("ingredient", "Ingredient name"))),
    args => IO.pure(if args.get("ingredient").contains("salmon") then "Out of stock" else "In stock")
  )

  val definitions = List(AgentDefinition(waiter), AgentDefinition(chef, tools = List(checkStock)))
  val startActive = List(Waiter)
```

- `description` là phần vai trò trong system prompt. Mahilo tự thêm danh sách agent có thể liên lạc và hướng dẫn dùng tool.
- `canContact = ContactRule.Only(Set(...))` để giới hạn agent này được nhắn cho ai.
- Mỗi agent tự có 3 tool chuẩn: `chat_with_agent`, `contact_human`, `get_message_history`. Bạn chỉ khai báo tool riêng.

**Bước 2: đăng ký ví dụ** trong `ServerMain.buildExample`, thêm một nhánh:

```scala
case "restaurant" =>
  Resource.pure(Example(RestaurantTemplates.definitions, RestaurantTemplates.startActive))
```

**Bước 3: chạy với LLM thật** (bộ não giả lập chỉ biết kịch bản có sẵn):

```bash
MAHILO_EXAMPLE=restaurant OPENAI_API_KEY=sk-... sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
scripts/mahilo-connect.sh --agent-name waiter
```

**Bước 4 (nên làm): viết test** theo mẫu `TeamOfAgentsSpec`. Dùng `TestKit.system(agents = ..., startActive = ..., humans = ...)` với `ScriptedLlmClient` để kiểm tra luồng mà không cần mạng.

---

## 9. Đổi engine cho một agent

Engine là "bộ máy suy nghĩ" của agent (port `AgentEngine`). Lõi Mahilo không biết engine nào đang chạy. Tool, broker, policy, telemetry luôn chạy trong lõi. Mỗi `AgentDefinition` có `engine: Option[AgentEngine]`, để `None` thì dùng engine gốc.

### 9a. LangGraph4j

Toàn bộ agent của ví dụ dispatcher dùng LangGraph4j:

```bash
MAHILO_ENGINE=langgraph4j MAHILO_LLM=scripted sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
```

Trong code, cho một agent cụ thể:

```scala
for
  model  <- ChatModelFromLlmClient.resource(llm)     // hoặc LangChain4jModels.openAi(key, "gpt-4o-mini", None)
  engine <- LangGraph4jEngine.resource(model)
yield AgentDefinition(mySpec, myTools, engine = Some(engine))
```

**Tự vẽ graph:** truyền `buildGraph` của riêng bạn. Hàm nhận `GraphParts` (model, danh sách tool, `executeTool`, `maxIterations`) và trả về `StateGraph[MahiloGraphState]`. Graph mặc định `ReactGraph.build` (agent ⇄ tools) ở `modules/adapter-langchain4j/.../LangGraph4jEngine.scala` là mẫu tốt nhất để sao chép. Ví dụ, thêm một node "reflect" trước `END`:

```scala
def myGraph(parts: GraphParts): StateGraph[MahiloGraphState] =
  // sao chép ReactGraph.build, thêm .addNode("reflect", ...) và đổi cạnh "end" -> "reflect", "reflect" -> END
  ???

LangGraph4jEngine.resource(model, buildGraph = myGraph)
```

Luôn chạy tool qua `parts.executeTool`, đừng gọi thẳng, để tin giữa các agent vẫn đi qua broker và policy.

### 9b. PydanticAI (service Python qua REST)

1. Chạy service: `PYDANTICAI_MODEL=demo uvicorn mahilo_pydanticai.app:app --port 8001` (thư mục `engines/pydanticai-engine`).
2. Chọn agent nào dùng nó:

   ```bash
   MAHILO_PYDANTICAI_URL=http://localhost:8001 MAHILO_PYDANTICAI_AGENTS=plumber MAHILO_LLM=scripted \
     sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
   ```

   Hoặc chạy cả hai bằng một lệnh: `scripts/run-pydanticai-demo.sh`.
3. Tuỳ biến riêng cho từng agent (output có cấu trúc, chỉ dẫn thêm) ở `engines/pydanticai-engine/mahilo_pydanticai/profiles.py`:

   ```python
   class Diagnosis(BaseModel):
       problem: str
       urgency: int

   PROFILES = {
       "ProductAgent": Profile(output_type=FeatureAnalysis),
       "plumber": Profile(output_type=Diagnosis),
   }
   ```

   Tool **không** khai báo ở Python: chúng được khai báo ở Scala và gửi sang trong mỗi lượt.
4. Nếu service Python chạy trên máy khác, đặt `MAHILO_PUBLIC_URL` thành địa chỉ mà máy đó gọi được về Mahilo.

### 9c. Engine tự viết bằng ngôn ngữ khác

Bất kỳ service nào làm đúng [`docs/remote-engine-contract.md`](remote-engine-contract.md) đều thay được PydanticAI: nhận `POST /v1/turns`, gọi tool bằng `POST {callback.url}/{tool}`, trả `{reply, tool_calls, stopped_early}`. Sau này khi viết lại PydanticAI bằng Scala, bạn chỉ cần một class hiện thực `AgentEngine` và đổi một dòng trong `ServerMain`.

---

## 10. Lưu trữ, khởi động lại, ký HMAC

- Tin giữa các agent và session hội thoại lưu ở SQLite (`MAHILO_DB`, mặc định `mahilo.db`).
- **Khởi động lại:** dừng server (Ctrl+C) rồi chạy lại với cùng `MAHILO_DB`. Agent nhớ lại hội thoại cũ. Tin còn `pending` được xử lý tiếp ngay (không phải đợi poll).
- **Bắt đầu sạch:** xoá file, hoặc trỏ `MAHILO_DB` sang file mới.
- **Ký HMAC:** `MAHILO_SECRET_KEY=bi-mat-cua-ban`. Mỗi tin được ký khi gửi và kiểm tra khi nhận. Tin sai chữ ký bị đánh dấu `failed` và không được xử lý. Đổi key giữa hai lần chạy thì các tin `pending` cũ sẽ bị từ chối.

Xem nhanh bằng `sqlite3`:

```bash
sqlite3 mahilo.db 'select sender, recipient, state from messages;'
```

---

## 11. Chạy test

```bash
sbt test                                    # 34 test Scala: domain, adapter, luồng hội thoại, HTTP/WS, engine REST, team_of_agents, CLI, Claude
sbt "bootstrap/testOnly *TeamOfAgentsSpec"  # chỉ một bộ test

cd engines/pydanticai-engine && pytest      # 4 test Python của service PydanticAI
```

Test chạy hoàn toàn offline. LLM được giả lập bằng `ScriptedLlmClient`, engine REST được giả lập bằng một server http4s nhỏ. `AnthropicSpec` cho adapter Claude nói chuyện với một Messages API giả để kiểm tra đúng định dạng gửi đi mà không cần key.

---

## 12. Xử lý sự cố

| Triệu chứng | Cách xử lý |
|---|---|
| sbt báo `429 Too Many Requests` khi tải thư viện | Tạo `~/.sbt/repositories` với nội dung `[repositories]`, `local`, `google: https://maven-central.storage-download.googleapis.com/maven2/` (mỗi dòng một mục), rồi chạy sbt với `-Dsbt.override.build.repos=true` |
| CLI báo `Không nối được tới ws://...` | Server chưa chạy, sai cổng (`--url`), hoặc sai tên agent (phân biệt hoa thường: `SalesAgent`) |
| CLI nhận `Agent X is not active.` | `curl -X POST localhost:8000/agents/X/activate`, hoặc để agent khác nhắn cho X trước |
| Chữ tiếng Việt hiện thành `?` hoặc `M├¼nh ─æ├ú` | Terminal không ở UTF-8: trên Windows chạy `chcp 65001` (xem mục 0b). Nếu vẫn lỗi ở các dòng có `[info]` phía trước thì bạn đang dùng bản cũ: bản mới cho server in thẳng ra terminal (`run / outputStrategy := Some(StdoutOutput)`), sbt không đọc lại bằng bảng mã cũ của Windows nữa |
| Server báo thiếu `OPENAI_API_KEY` / `ANTHROPIC_API_KEY` | Đặt key trong `.env` hoặc biến môi trường, hoặc dùng LLM miễn phí: `MAHILO_LLM=fake` / `ollama` / `gemini` (mục 4a) |
| `LLM HTTP 404 ... model "qwen2.5:3b" not found` (Ollama) | Chưa tải model: `ollama pull qwen2.5:3b` (hoặc đúng tên trong `MAHILO_LLM_MODEL`) |
| `Connection refused` tới `localhost:11434` | Ollama chưa chạy: mở app Ollama, hoặc chạy `ollama serve` |
| Ollama trả lời rất chậm, hoặc agent không gọi tool mà chỉ nói | Model quá nhỏ hoặc máy yếu. Thử `qwen2.5:7b` / `qwen3` nếu máy đủ RAM; model không có nhãn "tools" trên ollama.com sẽ không gọi được tool |
| Claude trả `401 authentication_error` | Key sai hoặc đã bị thu hồi. Tạo key mới ở https://platform.claude.com/settings/keys |
| Claude trả `429 rate_limit_error` | Vượt giới hạn tốc độ của tài khoản. SDK tự thử lại 2 lần; nếu vẫn lỗi thì đợi chút, hoặc dùng `MAHILO_LLM_EFFORT=low` / model nhỏ hơn |
| `WARNING: ... sun.misc.Unsafe ...` hoặc `System::load ... sqlite-jdbc` | Cảnh báo của JDK 24+, không phải lỗi. Bản mới đã tắt chúng cho server; vài dòng đầu do sbt in ra vẫn còn. Dùng JDK 21 để hết hẳn (xem mục 0b) |
| `[WARNING] IOApp main is running on a thread other than the main thread` | Cảnh báo nhầm của cats-effect khi chạy qua sbt trên JDK 25. Bản mới đã tắt (`-Dcats.effect.warnOnNonMainThreadDetected=false`); chương trình vẫn đúng vì `run` đã fork |
| `⚠️ Chưa đặt MAHILO_PYDANTICAI_URL` | Bình thường nếu bạn không chạy service Python. ProductAgent dùng engine gốc |
| ProductAgent không trả lời, log Scala có lỗi kết nối 8001 | Service PydanticAI chưa chạy. Kiểm tra bằng `curl localhost:8001/health` |
| Port 8000 bị chiếm | `PORT=8080 ...` cho server và `--url http://localhost:8080` cho CLI |
| Có proxy HTTP trong máy | `curl --noproxy '*' localhost:8000/...`, và đặt `NO_PROXY=localhost,127.0.0.1` cho Python |

Chưa hỗ trợ: voice (OpenAI Realtime + PyAudio) và xuất OpenTelemetry. Xem mục "Chưa port" trong [README](../README.md).
