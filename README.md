# mahilo-scala

Bản port của [Mahilo](https://github.com/wjayesh/mahilo) (Python, commit `6c49bca`, v0.5.0) sang **Scala 3**, tổ chức theo **Hexagonal Architecture** (Ports & Adapters). Mục tiêu là code dễ đọc để học, nên mỗi file có chú thích tiếng Việt và ghi rõ nó tương ứng với chỗ nào trong bản Python.

Dự án này độc lập hoàn toàn với Health Care demo, không dùng chung code.

📘 **Hướng dẫn sử dụng từng bước cho mỗi tình huống: [docs/user-guide.md](docs/user-guide.md)**

## Chạy thử trong 1 phút (không cần API key)

Cần JDK 17+ và [sbt](https://www.scala-sbt.org/download).

```bash
sbt test                                                        # 60 test (thêm 4 test pytest ở engines/pydanticai-engine)
sbt "bootstrap/runMain mahilo.bootstrap.DemoMain"               # kịch bản Dispatcher ↔ Plumber trong terminal
sbt "bootstrap/runMain mahilo.bootstrap.DemoMain --langgraph4j" # như trên, nhưng plumber chạy bằng LangGraph4j
```

Demo dùng một "bộ não" giả lập (`DemoBrain`) thay cho LLM, nên chạy offline mà vẫn đi qua đủ: tool calling, broker, hàng đợi, worker nền, `contact_human`, ký HMAC, telemetry.

Chạy server rồi cho mỗi agent một client, giống bản Python (`run_server.py` + `mahilo connect --agent-name X`):

```bash
# terminal 1: server (MAHILO_LLM=fake: bộ não giả lập; đổi sang ollama/gemini/anthropic/openai để dùng model thật)
MAHILO_LLM=fake sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"

# terminal 2, 3: client cho từng agent
scripts/mahilo-connect.sh --agent-name dispatcher
scripts/mahilo-connect.sh --agent-name plumber
```

Ví dụ **team_of_agents** (SalesAgent chạy engine gốc, MarketingAgent chạy LangGraph4j, ProductAgent chạy PydanticAI qua REST):

```bash
# terminal 1: service PydanticAI
cd engines/pydanticai-engine && PYDANTICAI_MODEL=demo uvicorn mahilo_pydanticai.app:app --port 8001
# terminal 2: server
MAHILO_EXAMPLE=team MAHILO_LLM=scripted MAHILO_PYDANTICAI_URL=http://localhost:8001 sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"
# terminal 3, 4
scripts/mahilo-connect.sh --agent-name SalesAgent
scripts/mahilo-connect.sh --agent-name MarketingAgent
```

**Dev team review code** (không cần API key): `Author` viết app quản lý sinh viên, `BugReviewer`, `DesignReviewer`,
`SecurityReviewer` review, Author sửa và gửi lại cho tới khi cả ba approve. Mỗi thành viên có thể dùng một LLM riêng
(Claude, ChatGPT, Gemini...). Chạy `MAHILO_EXAMPLE=devteam MAHILO_LLM=fake sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"`
rồi mở http://localhost:8000/ui/?split=1. Chi tiết: [user guide, mục 3b](docs/user-guide.md#3b-dev-team-tác-giả--3-reviewer-review-code).

![Dev team review code](docs/devteam-review.png)

**Hội đồng nghiên cứu liên ngành** (không cần API key): `PI` điều phối `Physicist`, `Chemist`, `Astronomer`,
`ComputerScientist`, `Skeptic` (phản biện) và `Engineer` qua các vòng quan điểm → phản biện → phản hồi → hồ sơ sản phẩm →
ký duyệt, để biến một nghiên cứu đã có lý thuyết thành hồ sơ làm được ngay. Chạy `MAHILO_EXAMPLE=research MAHILO_LLM=fake sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"`.
Chi tiết: [user guide, mục 3c](docs/user-guide.md#3c-hội-đồng-nghiên-cứu-liên-ngành-từ-lý-thuyết-đến-sản-phẩm).

**Hội đồng thẩm định tính mới** (cần LLM thật): 13 agent (`Chair`, 9 chuyên gia, 2 người phản biện, `Writer`) tranh luận
nhiều vòng xem chính Mahilo có đủ mới để qua phản biện tạp chí Q1 không, dựa trên một gói bằng chứng đã kiểm nguồn, rồi
viết hồ sơ bằng chứng. Chạy `MAHILO_EXAMPLE=novelty MAHILO_LLM=gemini`. Chi tiết: [user guide, mục 3d](docs/user-guide.md#3d-hội-đồng-thẩm-định-tính-mới-mahilo-có-đủ-mới-để-qua-q1-không).
Mọi kịch bản Mahilo đã có và đề xuất: [docs/scenarios.md](docs/scenarios.md).

![Hội đồng nghiên cứu](docs/research-council.png)

**Giao diện web** (không cần mở nhiều terminal): chạy server rồi mở http://localhost:8000/. Mỗi agent một tab
(xanh dương = điều phối, xanh lá = chuyên gia), xem song song, theo dõi tin giữa các agent, và trang **Settings**
để chọn LLM/model/API key thay cho `.env`. Chi tiết: [user guide, mục 0c](docs/user-guide.md#0c-giao-diện-web-thay-cho-nhiều-cửa-sổ-terminal).

![Giao diện web](docs/web-ui.png)

REST cũng dùng được: `curl -X POST localhost:8000/chat/dispatcher -d 'Toilet nhà tôi bị tắc'`, `curl localhost:8000/messages`.

Biến môi trường (xem `ServerMain.scala` hoặc [mục 4 của user guide](docs/user-guide.md#4-dùng-llm-thật)): `MAHILO_EXAMPLE` = `all` (mặc định) | `dispatcher` | `team` | `devteam` | `research` | `novelty`; `MAHILO_LLM` = `anthropic` (Claude) | `openai` | `langchain4j` | `ollama` (miễn phí, chạy trên máy) | `gemini` (gói miễn phí) | `fake` hay `scripted` (giả lập); `MAHILO_ENGINE` = `native` | `langgraph4j`; `MAHILO_LLM_MODEL`, `MAHILO_LLM_BASE_URL` (Ollama, vLLM... đều được), `MAHILO_DB`, `MAHILO_SECRET_KEY`, `MAHILO_POLICIES=anti_loop,message_length`, `PORT`, `MAHILO_PYDANTICAI_URL`, `MAHILO_PYDANTICAI_AGENTS`, `MAHILO_DELIVERY_WORKERS` (số agent chạy song song), `MAHILO_LLM_FALLBACK_MODELS`, `MAHILO_LLM_MIN_INTERVAL_MS`. Có thể ghi tất cả vào file `.env` (mẫu: [`.env.example`](.env.example)).

**Không có thẻ thanh toán?** Cài [Ollama](https://ollama.com), chạy `ollama pull qwen2.5:3b`, rồi ghi `MAHILO_LLM=ollama` vào `.env`: không cần key, không tốn tiền. Hoặc `MAHILO_LLM=gemini` với key miễn phí của Google. Xem [user guide, mục 4a](docs/user-guide.md#4a-llm-miễn-phí-không-cần-thẻ).

Dùng **Claude**: `cp .env.example .env`, đặt `MAHILO_LLM=anthropic` và điền `ANTHROPIC_API_KEY`, rồi chạy `sbt "bootstrap/runMain mahilo.bootstrap.ServerMain"`. Chạy trên Windows: xem [user guide, mục 0b](docs/user-guide.md#0b-chạy-trên-windows-powershell).

## Deploy lên Azure

Mahilo chạy trên **Azure Container Apps** (app `mahilo-web` trong `rg-service-scheduler`, dùng chung environment
`scheduler-env`, registry và Ollama với các app khác). Image build từ [`Dockerfile`](Dockerfile); GitHub Actions
([`ci-cd.yml`](.github/workflows/ci-cd.yml)) test, build, push lên ACR và roll out mỗi lần push lên `main`,
đăng nhập Azure bằng OpenID Connect (không lưu mật khẩu).

**Site:** https://mahilo-web.thankfulwater-c0ff0ffa.japaneast.azurecontainerapps.io/ui/

**Setup một lần** (chủ repo, trong https://shell.azure.com, Bash). Dùng link theo commit sha vì
`raw.githubusercontent.com` cache vài phút:

```bash
curl -fsSL https://raw.githubusercontent.com/Buithienphuoc/minor-thesis-mahilo/<commit-sha>/deploy/azure/setup.sh -o setup-mahilo.sh
bash setup-mahilo.sh          # hỏi GEMINI_API_KEY (key miễn phí ở https://aistudio.google.com/apikey)
```

Script in ra `AZURE_CLIENT_ID`, `AZURE_TENANT_ID`, `AZURE_SUBSCRIPTION_ID`: ghi vào khối `env:` của `ci-cd.yml`
(hoặc đặt làm GitHub Actions variables), merge, workflow sẽ deploy. Khi các giá trị này còn trống, workflow chỉ test
và build image, không deploy.

**Profile LLM trên Azure** (`MAHILO_EXAMPLE=all`, 17 agent):

| Agent | LLM |
| --- | --- |
| dispatcher, plumber, mold_specialist, SalesAgent, MarketingAgent, ProductAgent | Ollama `qwen2.5:1.5b` dùng chung (`http://portfolio-ollama/v1`) |
| Dev team: Author, BugReviewer, DesignReviewer, SecurityReviewer | Gemini, mỗi người một model (`gemini-3.5-flash`, `gemini-3-flash-preview`...) |
| Hội đồng nghiên cứu: PI, Physicist, Chemist, Astronomer, ComputerScientist, Skeptic, Engineer | Gemini, mỗi người một model |

Gemini hết quota ngày thì tự chuyển sang `MAHILO_GEMINI_FALLBACK_MODELS`. Không nhập key Gemini thì mọi agent chạy
bằng Ollama. Câu đầu tiên sau lúc vắng có thể mất 1–2 phút vì Ollama scale về 0.

**Admin token** (để đổi cấu hình trên trang Settings từ máy khác): `grep MAHILO_ADMIN_TOKEN ~/.mahilo-azure.env`
trong Cloud Shell, hoặc `az containerapp secret show -g rg-service-scheduler -n mahilo-web --secret-name admin-token`.
Lựa chọn trên trang Settings mất khi container khởi động lại; SQLite cũng vậy (chấp nhận được cho demo).

**Đổi LLM hay bộ agent** không cần build lại:

```bash
az containerapp update -g rg-service-scheduler -n mahilo-web --set-env-vars MAHILO_EXAMPLE=novelty   # hội đồng 13 agent
az containerapp update -g rg-service-scheduler -n mahilo-web --set-env-vars MAHILO_LLM=fake          # giả lập
MAHILO_EXAMPLE=research bash setup-mahilo.sh                                                         # chạy lại script cũng được
```

Trộn nhà cung cấp: `MAHILO_LLM_BASE_URL` chỉ áp cho `MAHILO_LLM`; agent chọn nhà cung cấp khác (vd
`MAHILO_RESEARCH_CS_LLM=ollama:qwen2.5:1.5b` khi `MAHILO_LLM=gemini`) lấy URL từ `MAHILO_OLLAMA_BASE_URL`.

**Bảo mật:** `/chat/{agent}` và `/ws/{agent}` mở công khai, ai có link cũng dùng được quota Gemini. Muốn chỉ mình
truy cập: `az containerapp ingress access-restriction set -g rg-service-scheduler -n mahilo-web --rule-name owner --ip-address <IP>/32 --action Allow`.
Xoá riêng Mahilo: xem đầu file [`deploy/azure/setup.sh`](deploy/azure/setup.sh).

## Kiến trúc

![Sơ đồ Hexagonal Architecture của mahilo-scala](docs/hexagonal-architecture.svg)

Cách đọc sơ đồ (mũi tên là chiều gọi):

- **Lõi (lục giác)** gồm `domain` (thuần Scala, không IO, không thư viện) và `application` (các service như `AgentRuntime`,
  `ToolLoopEngine`, `MessageBroker`, `PolicyEngine`, `DeliveryWorker`). Lõi chỉ nói chuyện với bên ngoài qua các trait trong
  `application/port`.
- **Port vào (bên trái, `port/in`)**: `ChatUseCase`, `InboxUseCase`, `AdminUseCase`, `ObservationQuery`. `adapter-http`
  (REST + WebSocket), `DemoMain` và test gọi vào lõi qua các port này; `DeliveryWorker` gọi `InboxUseCase` khi có tin mới.
- **Port ra (bên phải, `port/out`)**: mỗi port có thể có nhiều adapter. Ví dụ `LlmClient` có Claude, OpenAI, LangChain4j và bản giả
  lập; `AgentEngine` có vòng lặp gốc `ToolLoopEngine`, `LangGraph4jEngine` và `RemoteAgentEngine` (gọi service Python
  PydanticAI, service này gọi ngược tool qua `RemoteEngineRoutes`).
- **`bootstrap`** là composition root, nơi duy nhất biết mọi adapter. Đổi SQLite sang in-memory, hay OpenAI sang
  LangChain4j, chỉ là đổi biến môi trường đọc trong `ServerMain`.

Sơ đồ (file SVG) được vẽ theo code hiện tại; nếu thêm port hay adapter mới thì nhớ cập nhật `docs/hexagonal-architecture.svg`.

Luồng chạy từ lúc start server tới khi hai agent nói chuyện với nhau (các lần gọi OpenAI/Anthropic tô đỏ): xem [docs/sequence-diagram.md](docs/sequence-diagram.md).

Quy ước code: mỗi `class`, `object`, `trait`, `enum` nằm trong một file riêng, đặt tên theo kiểu đó (giống Java), và không khai báo class/object lồng nhau. Ngoại lệ duy nhất là companion object, vì Scala bắt buộc nó nằm cùng file với class (hoặc `opaque type`) của nó.

Quy tắc phụ thuộc, được sbt kiểm tra (module không khai báo `dependsOn` thì không import được):

| Module | Phụ thuộc | Thư viện ngoài |
|---|---|---|
| `domain` | không gì cả | **không có** |
| `application` | domain | cats-effect |
| `adapter-local` | application | không |
| `adapter-llm-openai` | application | circe (HTTP dùng JDK) |
| `adapter-llm-anthropic` | application | SDK Java chính thức của Anthropic (`com.anthropic:anthropic-java`) |
| `adapter-persistence-sqlite` | application | sqlite-jdbc, circe |
| `adapter-http` | application | http4s (Ember), circe |
| `adapter-langchain4j` | application | **LangChain4j 1.22.0, LangGraph4j 1.9.5** |
| `adapter-remote-engine` | application | http4s-dsl, circe (gọi engine ngoài qua REST) |
| `bootstrap` | tất cả adapter | logback |

Không adapter nào biết adapter khác. Đổi SQLite sang Postgres, hay OpenAI sang LangChain4j, chỉ sửa `bootstrap`.

## Đọc code theo thứ tự nào

1. `modules/domain`: từ vựng của hệ thống. Bắt đầu với `Envelope.scala`, `DeliveryState.scala`, `ChatMessage.scala`, `AgentSpec.scala`, rồi `policy/` và `prompt/PromptBuilder.scala`. Toàn hàm thuần, test ở `DomainSpec`.
2. `modules/application/.../port`: các trait. `port/in` là thứ thế giới bên ngoài được gọi; `port/out` là thứ lõi cần thế giới bên ngoài cung cấp.
3. `modules/application/.../service/AgentRuntime.scala`: trái tim, tương đương phần lớn `agent.py`. Đọc `chat`, rồi `processInbox`, rồi `executeTool`.
4. `ToolLoopEngine.scala` (vòng lặp tool-calling), `MessageBroker.scala`, `PolicyEngine.scala`, `DeliveryWorker.scala`.
5. `Mahilo.scala`: lắp các service lại với nhau.
6. Một adapter bất kỳ, ví dụ `adapter-local/InMemoryMessageStore.scala` cạnh `adapter-persistence-sqlite/SqliteMessageStore.scala`: cùng một port, hai cách hiện thực.
7. `bootstrap/DemoMain.scala`: đặt breakpoint ở đây và chạy theo luồng.
8. `bootstrap/ServerMain.scala`: composition root của server, chỗ chọn ví dụ, LLM và engine cho từng agent. Sau đó xem `test/.../TeamOfAgentsSpec.scala`.

## Đối chiếu Python → Scala

| Python | Scala | Ghi chú |
|---|---|---|
| `agent.py` `BaseAgent` (cấu hình) | `domain/agent/AgentSpec` | Template chỉ là một giá trị, không cần subclass |
| `agent.py` vòng lặp tool-calling (viết 2 lần) | `application/service/ToolLoopEngine` | Viết 1 lần, có giới hạn số vòng |
| `agent.py` `process_chat_message` / `process_queue_message` | `AgentRuntime.chat` / `processInbox` | Mutex mỗi agent |
| `agent.py` `contact_human` | `AgentRuntime.contactHuman` + port `HumanGateway` | Lõi không còn cầm WebSocket |
| `tools.py` `chat_with_agent` | `AgentRuntime.chatWithAgent` | Bỏ tham số `your_name` |
| `agent_manager.py` + `registry.py` (singleton) | `AgentDirectory`, `Mahilo.resource` | Không còn singleton toàn cục |
| `message_protocol.py` `MessageEnvelope`, `MessageType` | `domain/messaging/Envelope`, `MessageKind` | |
| `message_protocol.py` `MessageBroker` | `application/service/MessageBroker` | Event-driven, không poll |
| `message_store.py` | port `MessageStore` + `SqliteMessageStore`, `InMemoryMessageStore` | Thứ tự trả về ghi rõ trong port |
| `policy.py` | `domain/policy/*` (luật thuần) + `PolicyEngine` (gọi LLM) | |
| `session.py` | `domain/conversation/Session` + port `SessionRepository` | |
| `llm_config.py` (LiteLLM) | port `LlmClient` + `OpenAiCompatibleLlmClient` / `LangChain4jLlmClient` / `AnthropicLlmClient` | Claude dùng SDK Java chính thức của Anthropic (module `adapter-llm-anthropic`) |
| `integrations/langgraph/*` | port `AgentEngine` + `LangGraph4jEngine` | Xem mục dưới |
| `integrations/pydanticai/*` | port `AgentEngine` + `RemoteAgentEngine` → service Python `engines/pydanticai-engine` | Xem mục PydanticAI |
| `server.py` | `adapter-http` (`MahiloRoutes`, `WebSocketHumanGateway`) + `DeliveryWorker` | |
| `monitoring.py` | port `Telemetry` + `InMemoryTelemetry` | |
| `templates/centralized/*` | `bootstrap/templates/CentralizedTemplates` | Prompt giữ nguyên |
| `examples/team_of_agents/*` + `control_plane.py` | `bootstrap/templates/TeamOfAgentsTemplates` + `ServerMain` (`MAHILO_EXAMPLE=team`) | Prompt, tool và dữ liệu giả giữ nguyên; `FeatureAnalysis` ở `engines/pydanticai-engine/.../profiles.py` |
| `cli.py` + `client.py` (`mahilo connect`) | `modules/cli` (`MahiloCli`) + `scripts/mahilo-connect.sh` | Chỉ phụ thuộc JDK, không phụ thuộc lõi; `--json` gửi giống hệt client Python |

## LangChain4j và LangGraph4j

Bản Python có `integrations/langgraph`: bọc một `StateGraph` của LangGraph thành agent Mahilo, và tool `chat_with_agent` được bọc bằng `@tool` của langchain-core. Bản Scala giữ khả năng đó bằng hai thư viện JVM tương ứng, gom trong module `adapter-langchain4j`:

- **`LangChain4jLlmClient`** hiện thực port `LlmClient` bằng `ChatModel` của LangChain4j. Vai trò giống LiteLLM: đổi provider (OpenAI, Anthropic, Gemini, Ollama...) bằng cách đổi `ChatModel`.
- **`LangGraph4jEngine`** hiện thực port `AgentEngine` bằng một `StateGraph` của LangGraph4j. Graph mặc định (`ReactGraph`) là `agent ⇄ tools`, giống `ToolNode` + `tools_condition` trong ví dụ `langgraph_marketing_agent.py`. Muốn graph riêng thì truyền `buildGraph`.
- Tool trong graph không tự chạy mà gọi ngược về lõi Mahilo (`AgentTurn.executeTool`), nên agent LangGraph4j vẫn đi qua broker, policy, telemetry y như agent thường.
- Chọn engine theo từng agent: `AgentDefinition(spec, engine = Some(langGraphEngine))`. Trong demo, chỉ plumber chạy bằng LangGraph4j, dispatcher vẫn dùng vòng lặp gốc, và hai bên vẫn nói chuyện bình thường qua hàng đợi.
- `ChatModelFromLlmClient` làm chiều ngược lại (biến `LlmClient` giả lập thành `ChatModel`) để test và demo LangGraph4j không cần API key.

## PydanticAI: service Python riêng, nói chuyện qua REST

PydanticAI không phải phần lõi của Mahilo: bên Python nó chỉ nằm trong `integrations/pydanticai/` (một subclass adapter của `BaseAgent`). Chưa có bản tương đương trên JVM, nên ở đây nó chạy thành một **service Python riêng** ở [`engines/pydanticai-engine`](engines/pydanticai-engine/README.md) và chỉ nói chuyện với Mahilo-Scala qua REST:

```
Mahilo-Scala ── POST /v1/turns ──────────────────────────► pydanticai-engine (FastAPI + PydanticAI)
             ◄─ POST /engine/turns/{id}/tools/{tool} ──── (PydanticAI muốn gọi tool)
             ── {"result": ...} ─────────────────────────►
             ◄─ {"reply", "tool_calls"} ─────────────────
```

- Hợp đồng: [`docs/remote-engine-contract.md`](docs/remote-engine-contract.md).
- Phía Scala: module `adapter-remote-engine`, gồm `RemoteAgentEngine` (hiện thực port `AgentEngine`), `RemoteEngineRoutes` (route callback) và `RemoteTurnRegistry` (callback chỉ hợp lệ khi lượt còn đang chạy).
- Tool không chạy ở Python mà chạy ở Mahilo-Scala, nên broker, policy và telemetry vẫn áp dụng.
- Bật cho agent nào thì đặt `MAHILO_PYDANTICAI_URL=http://localhost:8001 MAHILO_PYDANTICAI_AGENTS=plumber`. Chạy cả hai cùng lúc: `scripts/run-pydanticai-demo.sh`.
- Sau này viết lại PydanticAI bằng Scala thì chỉ cần thêm một `AgentEngine` mới và đổi một dòng ở `ServerMain`. Lõi, hợp đồng và các agent khác giữ nguyên.

## Những gì đổi so với Python (sửa các lỗi trong bản phân tích, mục 9)

1. Không còn trạng thái dùng chung giữa các agent (`_voice_connections` ở mức class, mutable default).
2. `anti_loop` so với tin **mới nhất**: port `MessageStore.conversation` trả cũ → mới và ghi rõ trong kiểu.
3. `PolicyViolation` có thời điểm thật cho từng vi phạm.
4. Agent LangGraph xử lý được tin trong hàng đợi (bản Python bỏ qua và không ack).
5. Không tạo event loop lồng nhau; mọi thứ là `IO`.
6. Tool lỗi hoặc không tồn tại vẫn sinh tin `tool` trả lời, LLM không bị provider từ chối.
7. Tin bị policy chặn: LLM gửi nhận ngay lý do trong kết quả tool, thay vì "Message sent".
8. Người gửi lấy từ agent đang chạy, LLM không tự khai tên được nữa; kiểm tra `can_contact` và chặn tự nhắn cho mình.
9. Session lưu theo `name` của agent, và mỗi agent có `Mutex` nên chat trực tiếp và hộp thư không chạy chồng nhau.
10. Hàng đợi event-driven (`Queue` của cats-effect) thay cho poll SQLite mỗi giây; khởi động lại thì tự đánh thức agent còn tin pending.
11. Prompt và bộ tool thống nhất: chat trực tiếp trả lời thẳng người dùng, `contact_human` chỉ dùng khi xử lý hộp thư.
12. Có test cho lõi (34 test), log lỗi qua `Console` thay cho `print`.
13. Tin sai chữ ký bị đánh dấu `failed` (Python để `pending` mãi và quét lại mỗi giây).

## Chưa port

- **Voice (OpenAI Realtime)** và client PyAudio. Muốn thêm: một adapter WebSocket proxy trong `adapter-http`, cộng một hiện thực `HumanGateway` có thể "nói".
- **Xuất OpenTelemetry**: hiện chỉ đếm trong RAM; thêm adapter otel4s hiện thực port `Telemetry`.
- Đường gọi OpenAI thật (`OpenAiCompatibleLlmClient`, `LangChain4jModels.openAi`) đã compile và test phần chuyển đổi JSON, nhưng chưa gọi thử với API key thật.
