// MAHILO // GRID: bảng "Hội đồng nghiên cứu" (bộ agent research). Dùng chung $, el, state, diffLines... của app.js.
// Cột phải: các giai đoạn + ma trận ai đã nộp gì. Giữa: tranh luận theo giai đoạn và các bản hồ sơ (có diff, chữ ký).
"use strict";

const RS = {
  board: null,
  view: "debate",       // "debate" hoặc số phiên bản hồ sơ đang xem
  follow: true,         // tự theo giai đoạn / bản mới nhất
  diff: false,          // hồ sơ: diff với bản trước
  key: "",              // dữ liệu đã vẽ, để không vẽ lại (mất vị trí cuộn) khi không có gì mới
  seen: new Set(),      // ô / đóng góp đã hiện, để nháy cái mới
  announced: new Set(), // "1:v2" đã báo trong tab Engineer
};

const RS_COLS = [
  { phase: "positions", label: "Q.điểm", title: "Quan điểm độc lập" },
  { phase: "critique", label: "P.biện", title: "Phản biện" },
  { phase: "rebuttal", label: "P.hồi", title: "Phản hồi phản biện" },
];
const RS_MARK = { APPROVE: "✓", OBJECT: "✗" };

async function pollResearch() {
  let b;
  try {
    const res = await fetch("/api/research/board");
    if (res.status === 404) { showResearch(null); return; }
    b = await res.json();
  } catch (_) { return; }
  showResearch(b);
}

// Bảng dạng chung (hội đồng thẩm định gửi kèm members / columns / signers / critics); hội đồng nghiên cứu cũ thì suy ra.
function rsMembers(b) { return b.members || [...b.disciplines, b.skeptic, b.engineer]; }
function rsCritics(b) { return b.critics || [b.skeptic.name]; }
function rsSigners(b) { return b.signers || [...b.disciplines.map((m) => m.name), b.skeptic.name]; }
function rsColumns(b) {
  if (b.columns) return b.columns;
  const d = b.disciplines.map((m) => m.name);
  return RS_COLS.map((c) => ({ id: c.phase, label: c.label, title: c.title, members: c.phase === "critique" ? [b.skeptic.name] : d }));
}
function rsMember(b, name) { return [b.pi, ...rsMembers(b)].find((m) => m.name === name) || { name, title: "", llm: "" }; }

function showResearch(b) {
  RS.board = b;
  document.body.classList.toggle("has-research", !!b);
  $("#research").classList.toggle("hidden", !b);
  if (!b) { $("#rs-btn").classList.add("hidden"); closeResearch(); return; }
  $("#rs-btn").classList.remove("hidden");
  const box = $("#research");
  box.className = `research ${b.phase}`;
  $("#rs-council").textContent = b.council || "Hội đồng nghiên cứu";
  $("#rs-role").textContent = b.council || "Hội đồng nghiên cứu";
  // Nhiều vòng phản biện: cột phải rộng hơn để ma trận không bị cắt.
  document.body.classList.toggle("rs-wide", rsColumns(b).length > 3);
  $("#rs-status").textContent = b.phase === "done" ? (b.consensus === false ? "■ kết thúc, còn bất đồng" : "✓ đã duyệt") : b.phase_label;

  // Thanh giai đoạn.
  const steps = $("#rs-steps");
  steps.replaceChildren();
  const cur = b.phases.findIndex((p) => p.id === b.phase);
  b.phases.forEach((p, i) => {
    const s = el("li", i < cur ? "past" : i === cur ? "now" : "", p.label);
    steps.append(s);
  });
  $("#rs-question").textContent = b.topic_id ? b.question : "Chưa có đề tài. Nhắn PI một hướng nghiên cứu để bắt đầu.";

  // Ma trận: thành viên × (quan điểm, phản biện, phản hồi, v1, v2, ...).
  const grid = $("#rs-grid");
  grid.replaceChildren();
  const head = el("tr");
  head.append(el("th", null, "Thành viên"));
  for (const c of rsColumns(b)) { const th = el("th", null, c.label); th.title = c.title; head.append(th); }
  for (const a of b.artifacts) head.append(el("th", null, `v${a.version}`));
  grid.append(head);
  for (const m of rsMembers(b)) {
    const tr = el("tr");
    const who = el("td", "who");
    who.append(el("span", "n", m.name), el("span", "l", m.llm));
    tr.append(who);
    for (const c of rsColumns(b)) {
      const part = c.members.includes(m.name);
      const done = b.contributions.find((x) => x.member === m.name && x.phase === c.id);
      const td = el("td");
      if (!part) td.append(el("span", "chip none", "·"));
      else if (done) td.append(rsChip(`${b.topic_id}:${c.id}:${m.name}`, "chip DONE", "✓", done.content));
      else td.append(el("span", `chip ${b.phase === c.id && b.waiting_for.includes(m.name) ? "wait" : ""}`, "…"));
      tr.append(td);
    }
    for (const a of b.artifacts) {
      const td = el("td");
      if (m.name === b.engineer.name) td.append(rsChip(`${b.topic_id}:v${a.version}:${m.name}`, "chip DONE", "📄", a.changes));
      else {
        const s = a.sign_offs.find((x) => x.member === m.name);
        const latest = a === b.artifacts[b.artifacts.length - 1];
        if (s) td.append(rsChip(`${b.topic_id}:v${a.version}:${m.name}`, `chip ${s.verdict}`, RS_MARK[s.verdict] || "?", s.comments));
        else td.append(el("span", `chip ${latest && b.waiting_for.includes(m.name) ? "wait" : ""}`, "…"));
      }
      tr.append(td);
    }
    grid.append(tr);
  }
  $("#rs-open").disabled = !b.topic_id;
  rsAnnounce(b);
  renderResearch();
}

function rsChip(key, cls, text, title) {
  const chip = el("span", cls, text);
  chip.title = title;
  if (!RS.seen.has(key) && RS.seen.size) chip.classList.add("fresh");
  RS.seen.add(key);
  return chip;
}

/** Mỗi bản hồ sơ mới: ghi một tin vào tab Engineer, bấm để mở. */
function rsAnnounce(b) {
  const eng = state.views.get(b.engineer.name);
  for (const a of b.artifacts) {
    const key = `${b.topic_id}:v${a.version}`;
    if (RS.announced.has(key)) continue;
    RS.announced.add(key);
    if (!eng) continue;
    const li = el("li", "msg agent code-note");
    li.append(el("span", "meta", `${b.engineer.name} · submit_artifact · ${now()}`),
      document.createTextNode(`📄 Đã nộp hồ sơ v${a.version}: ${a.changes} Bấm để xem.`));
    li.append(el("pre", null, a.content.split("\n").slice(0, 8).join("\n")));
    li.addEventListener("click", () => openResearch(a.version));
    if (eng.thinking) eng.log.insertBefore(li, eng.thinking); else eng.log.append(li);
    scrollDown(eng);
  }
}

// ---------------------------------------------------------------- Khung giữa: tranh luận + hồ sơ

function openResearch(view) {
  if (!RS.board || !RS.board.topic_id) return;
  if (typeof closePr === "function") closePr();
  RS.follow = view === undefined;
  RS.view = view === undefined ? rsAutoView(RS.board) : view;
  document.body.classList.add("rs-open");
  $("#rsview").classList.remove("hidden");
  RS.key = "";
  renderResearch();
}

function closeResearch() {
  document.body.classList.remove("rs-open");
  $("#rsview").classList.add("hidden");
  // Tab đang chọn bị ẩn khi xem hội đồng nên không tự cuộn được: cuộn xuống tin mới nhất khi quay lại.
  const v = state.views.get(state.selected);
  if (v) scrollDown(v);
}

/** Đang tranh luận thì xem tranh luận; đã có hồ sơ thì xem bản mới nhất. */
function rsAutoView(b) {
  return b.artifacts.length ? b.artifacts[b.artifacts.length - 1].version : "debate";
}

function renderResearch() {
  if ($("#rsview").classList.contains("hidden")) return;
  const b = RS.board;
  if (!b) return;
  if (RS.follow) RS.view = rsAutoView(b);
  const key = JSON.stringify([b.topic_id, b.phase, b.contributions.length, b.artifacts.map((a) => [a.version, a.sign_offs.length]), RS.view, RS.diff]);
  if (key === RS.key) return;
  RS.key = key;

  $("#rs-title").textContent = b.question;
  $("#rs-deliverable").replaceChildren(el("b", null, "Sản phẩm cần ra: "), document.createTextNode(b.deliverable));
  const tabs = $("#rs-tabs");
  tabs.replaceChildren();
  const tab = (label, view, cls = "") => {
    const t = el("button", `btn ghost small ${RS.view === view ? "on" : ""} ${cls}`, label);
    t.type = "button";
    t.addEventListener("click", () => { RS.follow = false; RS.view = view; renderResearch(); });
    tabs.append(t);
  };
  tab(`Tranh luận (${b.contributions.length})`, "debate");
  for (const a of b.artifacts) {
    const ok = a.sign_offs.length === rsSigners(b).length && a.sign_offs.every((s) => s.verdict === "APPROVE");
    const obj = a.sign_offs.some((s) => s.verdict === "OBJECT");
    tab(`Hồ sơ v${a.version}${ok ? " ✓" : obj ? " ✗" : ""}`, a.version, ok ? "APPROVED" : obj ? "CHANGES" : "");
  }
  const body = $("#rs-body");
  body.replaceChildren();
  const mode = $("#rs-mode");
  if (RS.view === "debate") { mode.classList.add("hidden"); rsDebate(b, body); }
  else {
    const a = b.artifacts.find((x) => x.version === RS.view) || b.artifacts[b.artifacts.length - 1];
    const prev = b.artifacts.find((x) => x.version === a.version - 1);
    mode.classList.toggle("hidden", !prev);
    mode.textContent = RS.diff ? "Xem toàn bộ hồ sơ" : `Diff với v${a.version - 1}`;
    rsArtifact(b, a, RS.diff && prev ? prev : null, body);
  }
}

function rsDebate(b, body) {
  let firstFresh = null;
  const critics = rsCritics(b);
  for (const p of rsColumns(b).map((c) => ({ id: c.id, label: c.title }))) {
    const cs = b.contributions.filter((c) => c.phase === p.id);
    const sec = el("section", `rs-phase ${p.id}`);
    sec.append(el("h3", null, `${p.label}${b.phase === p.id ? " · đang chờ " + b.waiting_for.join(", ") : ""}`));
    if (!cs.length) sec.append(el("p", "hint", b.phase === p.id ? "Đang chờ thành viên nộp…" : "Chưa tới giai đoạn này."));
    for (const c of cs) {
      const m = rsMember(b, c.member);
      const k = `card:${b.topic_id}:${p.id}:${c.member}`;
      const fresh = !RS.seen.has(k) && RS.seen.size > 0;
      RS.seen.add(k);
      const card = el("article", `rs-card ${critics.includes(c.member) ? "skeptic" : ""}${fresh ? " fresh" : ""}`);
      card.append(el("header", null, `${m.name} · ${m.title} · ${m.llm}`), el("div", "txt", c.content));
      sec.append(card);
      if (fresh && !firstFresh) firstFresh = card;
    }
    body.append(sec);
  }
  if (firstFresh) firstFresh.scrollIntoView({ block: "center", behavior: "smooth" });
}

function rsArtifact(b, a, prev, body) {
  // Chữ ký của hội đồng lên đầu.
  const signs = el("div", "rs-signs");
  for (const m of rsSigners(b).map((n) => rsMember(b, n))) {
    const s = a.sign_offs.find((x) => x.member === m.name);
    const box = el("div", `cmt ${s ? (s.verdict === "APPROVE" ? "APPROVE" : "OBJECT") : "pending"}`);
    const who = el("span", "who", `${m.name} · ${m.llm}`);
    who.append(el("span", "v", s ? (s.verdict === "APPROVE" ? "✓ APPROVE" : "✗ OBJECT") : "… chưa ký"));
    box.append(who, document.createTextNode(s ? s.comments : ""));
    signs.append(box);
  }
  body.append(el("p", "pr-changes rs-changes", `${b.engineer.name} (${b.engineer.llm}) nộp v${a.version}: ${a.changes}`), signs);
  const doc = el("div", "rs-doc");
  if (prev) {
    for (const row of diffLines(prev.content.split("\n"), a.content.split("\n"))) {
      const div = el("div", `ln ${row.type === "same" ? "" : row.type}`.trim());
      div.append(el("span", "sign", row.type === "add" ? "+" : row.type === "del" ? "−" : " "), el("span", "src", row.text || " "));
      doc.append(div);
    }
    doc.classList.add("diff");
  } else rsMarkdown(a.content, doc);
  body.append(doc);
}

/** Markdown tối giản (tiêu đề, gạch đầu dòng, bảng, đoạn) dựng bằng DOM, không chèn HTML. */
function rsMarkdown(text, root) {
  let list = null, table = null;
  const flush = () => { list = null; table = null; };
  for (const line of text.split("\n")) {
    const t = line.trim();
    if (!t) { flush(); continue; }
    if (t.startsWith("# ")) { flush(); root.append(el("h2", null, t.slice(2))); continue; }
    if (t.startsWith("## ")) { flush(); root.append(el("h3", null, t.slice(3))); continue; }
    if (t.startsWith("### ")) { flush(); root.append(el("h4", null, t.slice(4))); continue; }
    if (t.startsWith("|")) {
      if (/^\|[\s|:-]+\|$/.test(t)) continue;
      if (!table) { table = el("table"); root.append(table); list = null; }
      const tr = el("tr");
      for (const cell of t.slice(1, -1).split("|")) tr.append(el(table.children.length ? "td" : "th", null, cell.trim()));
      table.append(tr);
      continue;
    }
    if (t.startsWith("- ")) {
      if (!list) { list = el("ul"); root.append(list); table = null; }
      list.append(el("li", null, t.slice(2)));
      continue;
    }
    flush();
    root.append(el("p", null, t));
  }
}

document.addEventListener("DOMContentLoaded", () => {
  $("#rs-btn").addEventListener("click", () => (document.body.classList.contains("rs-open") ? closeResearch() : openResearch()));
  $("#rs-open").addEventListener("click", () => openResearch());
  $("#rs-close").addEventListener("click", closeResearch);
  $("#rs-mode").addEventListener("click", () => { RS.diff = !RS.diff; renderResearch(); });
  pollResearch();
  setInterval(() => { if (!state.restarting) pollResearch(); }, 1500);
});
