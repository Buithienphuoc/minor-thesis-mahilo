# Hội đồng thẩm định tính mới: lần chạy thật ngày 05/12/2026

Kết quả một lần chạy `MAHILO_EXAMPLE=novelty` bằng **Gemini thật** (gói miễn phí), không phải LLM giả lập.

| File | Nội dung |
|---|---|
| [`bien-ban-2026-12-05.md`](bien-ban-2026-12-05.md) | Biên bản đầy đủ (`/api/novelty/transcript.md`): 31 ý kiến, 3 bản hồ sơ, 33 chữ ký |
| [`board-2026-12-05.json`](board-2026-12-05.json) | Toàn bộ bảng dạng JSON (`/api/research/board`) |
| [`novelty-council.png`](novelty-council.png) | Giao diện lúc ký hồ sơ v3 |

**Diễn biến:** quan điểm (9) → phản biện vòng 1 (2) → phản hồi vòng 1 (9) → phản biện vòng 2 (2) → phản hồi vòng 2 (9)
→ hồ sơ v1 (3 APPROVE, 8 OBJECT) → v2 (7 APPROVE, 4 OBJECT) → v3: **10 APPROVE, 1 OBJECT (ReviewerTwo)**. Đã hết 3 bản
nên hội đồng kết thúc và **ghi nhận bất đồng**, không có đồng thuận.

**Model được gán** (nhãn trên tab): Chair `gemini-3.1-flash-lite-preview`; ReviewerTwo, Writer `gemini-3-flash-preview`;
PriorArtHunter, EvalDesigner, NoveltyScout `gemini-3.5-flash`; MasResearcher, HitlExpert `gemini-3.6-flash`;
SoftwareArchitect, ProtocolExpert `gemini-3.5-flash-lite`; CscwResearcher `gemini-flash-lite-latest`;
Practitioner, Ethicist `gemini-3.1-flash-lite`. Có 4 lần model hết quota ngày và adapter chuyển sang
`gemini-3.1-flash-lite-preview` (3 lần từ `gemini-3.5-flash`, 1 lần từ `gemini-3.6-flash`); log server không ghi lần đó
là của agent nào.

**Giới hạn cần nói rõ khi trích dẫn:** các "chuyên gia" đều là model Gemini cỡ flash/lite, cùng đọc một gói bằng chứng
(`modules/bootstrap/src/main/resources/novelty/evidence-pack.md`) nên cách chọn bằng chứng trong gói ảnh hưởng tới kết luận.
Đây là một công cụ rà soát lập luận, không thay cho phản biện của người thật và không phải là thực nghiệm.

Kết luận rút ra từ lần chạy này và việc cần làm tiếp: [../novelty-assessment.md](../novelty-assessment.md).

## Lần chạy lại ngày 06/12/2026: kiểm tra prior art thời LLM

Evidence pack được bổ sung mục E (18 công trình 2024–2026: MPAC, GAIA, Present, CalBench, HiL-Bench, Act or Escalate...).
Chạy với `MAHILO_NOVELTY_ROUNDS=1`, `MAHILO_NOVELTY_MAX_VERSIONS=2` vì quota ngày còn ít.

| File | Nội dung |
|---|---|
| [`bien-ban-2026-12-06.md`](bien-ban-2026-12-06.md) | 20 ý kiến, 2 bản hồ sơ, 22 chữ ký |
| [`board-2026-12-06.json`](board-2026-12-06.json) | Toàn bộ bảng dạng JSON |
| [`novelty-council-2026-12-06.png`](novelty-council-2026-12-06.png) | Giao diện lúc kết thúc |

**Diễn biến:** quan điểm (9), phản biện (2), phản hồi (9); hồ sơ v1 được 1 APPROVE, 10 OBJECT; v2 được 8 APPROVE,
3 OBJECT (ReviewerTwo, PriorArtHunter, CscwResearcher). Kết thúc không có đồng thuận.

**Model:** Chair `gemini-flash-lite-latest`; ReviewerTwo, PriorArtHunter, HitlExpert `gemini-3-flash-preview`;
MasResearcher, NoveltyScout, Writer `gemini-3.5-flash`; CscwResearcher, EvalDesigner `gemini-3.1-flash-lite-preview`;
SoftwareArchitect, ProtocolExpert `gemini-3.5-flash-lite`; Practitioner, Ethicist `gemini-3.1-flash-lite`.
Có 3 lần hết quota ngày và adapter chuyển sang `gemini-3.1-flash-lite-preview` (2 lần từ `gemini-3.5-flash`,
1 lần từ `gemini-3-flash-preview`).
