// MAHILO // GRID: mỗi agent một tab, mỗi tab một WebSocket tới /ws/{agent}, đúng như mỗi terminal chạy CLI.
// JavaScript thuần, không cần build. Mọi chuỗi từ server đều gắn bằng textContent (không chèn HTML).
"use strict";

const $ = (sel, root = document) => root.querySelector(sel);
const el = (tag, cls, text) => {
  const n = document.createElement(tag);
  if (cls) n.className = cls;
  if (text !== undefined) n.textContent = text;
  return n;
};

const state = {
  agents: [],            // [{name, kind, short_description, active, role}]
  views: new Map(),      // name -> {tab, panel, log, conn, activateBtn, ws, unread, thinking, retry}
  selected: null,
  split: false,
  restarting: false,
  seenMessages: new Set(),
  loggedMessages: new Set(), // tin giữa agent đã ghi vào tab của người gửi/nhận
  settings: null,
  review: null,              // bảng code review của bộ dev team (null = bộ agent không có)
  reviewSeen: new Set(),     // "v1:BugReviewer" đã hiện, để nháy ô mới
  codeVersion: null,         // phiên bản đang xem trong PR view (null = luôn theo bản mới nhất)
  diffMode: true,            // PR view: diff với bản trước (true) hay toàn bộ code (false)
  prKey: "",                 // dữ liệu PR view đã vẽ, để không vẽ lại (mất vị trí cuộn) khi không có gì mới
  seenComments: new Set(),   // comment đã hiện, để nháy và cuộn tới comment mới
  announcedVersions: new Set(), // "1:v2" đã báo trong tab Author
};

const wsUrl = (agent) => `${location.protocol === "https:" ? "wss" : "ws"}://${location.host}/ws/${encodeURIComponent(agent)}`;
const roleOf = (name) => (state.agents.find((a) => a.name === name) || {}).role || "expert";
const roleLabel = (role) => (role === "orchestrator" ? "Orchestration" : "Expert");
const now = () => new Date().toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit", second: "2-digit" });

async function api(path, options = {}) {
  const res = await fetch(path, { headers: { "Content-Type": "application/json" }, ...options });
  const body = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(body.error || `${res.status} ${res.statusText}`);
  return body;
}

// ---------------------------------------------------------------- Agent và tab

async function loadAgents() {
  const list = await api("/agents");
  // Điều phối trước, chuyên gia sau; giữ thứ tự server trong mỗi nhóm.
  list.sort((a, b) => (a.role === b.role ? 0 : a.role === "orchestrator" ? -1 : 1));
  state.agents = list;
  renderTabs();
  for (const a of list) ensureView(a);
  for (const [name, v] of state.views) {
    if (!list.some((a) => a.name === name)) { disconnect(v); v.panel.remove(); state.views.delete(name); }
  }
  if (!state.selected || !state.views.has(state.selected)) select(list[0] && list[0].name);
  updateFlags();
}

function renderTabs() {
  const nav = $("#tabs");
  nav.replaceChildren();
  for (const role of ["orchestrator", "expert"]) {
    const group = state.agents.filter((a) => a.role === role);
    if (!group.length) continue;
    nav.append(el("h3", null, role === "orchestrator" ? "Orchestration" : "Expert"));
    for (const a of group) {
      const tab = el("button", `tab ${role}`);
      tab.type = "button";
      tab.dataset.agent = a.name;
      tab.append(el("span", "t-name", a.name), el("span", "t-kind", a.kind));
      const flags = el("span", "t-flags");
      flags.append(el("span", "t-badge hidden", "0"), el("span", "t-dot"));
      tab.append(flags);
      tab.addEventListener("click", () => select(a.name));
      nav.append(tab);
      const v = state.views.get(a.name);
      if (v) v.tab = tab;
    }
  }
  highlightSelected();
}

function ensureView(agent) {
  if (state.views.has(agent.name)) {
    const v = state.views.get(agent.name);
    v.tab = $(`.tab[data-agent="${CSS.escape(agent.name)}"]`);
    return v;
  }
  const panel = $("#panel-tpl").content.firstElementChild.cloneNode(true);
  panel.classList.add(agent.role);
  panel.dataset.agent = agent.name;
  $(".name", panel).textContent = agent.name;
  $(".role", panel).textContent = roleLabel(agent.role);
  $(".panel-desc", panel).textContent = agent.short_description || agent.kind;
  panel.addEventListener("mousedown", () => { if (state.split) select(agent.name); });
  $("#panels").append(panel);

  const v = {
    name: agent.name, panel, tab: $(`.tab[data-agent="${CSS.escape(agent.name)}"]`),
    log: $(".log", panel), conn: $(".conn", panel), activateBtn: $(".activate", panel),
    input: $(".composer input", panel), ws: null, unread: 0, thinking: null, retry: 0,
  };
  $(".composer", panel).addEventListener("submit", (e) => { e.preventDefault(); send(v); });
  v.activateBtn.addEventListener("click", () => activate(v));
  state.views.set(agent.name, v);
  connect(v);
  return v;
}

function select(name) {
  if (!name) return;
  closePr();
  state.selected = name;
  const v = state.views.get(name);
  if (v) { v.unread = 0; v.input.focus({ preventScroll: true }); }
  highlightSelected();
  updateFlags();
}

function highlightSelected() {
  for (const t of document.querySelectorAll(".tab")) t.classList.toggle("selected", t.dataset.agent === state.selected);
  for (const p of document.querySelectorAll(".panel")) p.classList.toggle("selected", p.dataset.agent === state.selected);
}

function updateFlags() {
  for (const a of state.agents) {
    const v = state.views.get(a.name);
    if (!v) continue;
    const open = v.ws && v.ws.readyState === WebSocket.OPEN;
    v.conn.textContent = open ? (a.active ? "● trực tuyến" : "● đã nối · chưa kích hoạt") : "○ mất kết nối";
    v.conn.className = `conn ${open ? "on" : "off"}`;
    v.activateBtn.classList.toggle("hidden", a.active);
    if (v.tab) {
      $(".t-dot", v.tab).classList.toggle("on", open && a.active);
      $(".t-dot", v.tab).title = a.active ? "Đang hoạt động" : "Chưa kích hoạt";
      const badge = $(".t-badge", v.tab);
      badge.textContent = String(v.unread);
      badge.classList.toggle("hidden", v.unread === 0);
    }
  }
}

async function activate(v) {
  try {
    await api(`/agents/${encodeURIComponent(v.name)}/activate`, { method: "POST" });
    addMessage(v, "sys", `${v.name} đã được kích hoạt`);
    await loadAgents();
  } catch (e) {
    addMessage(v, "error", e.message, "Lỗi");
  }
}

// ---------------------------------------------------------------- WebSocket

function connect(v) {
  if (state.restarting) return;
  const ws = new WebSocket(wsUrl(v.name));
  v.ws = ws;
  ws.onopen = () => {
    v.retry = 0;
    addMessage(v, "sys", `Đã nối ${wsUrl(v.name)}`);
    updateFlags();
  };
  ws.onmessage = (ev) => receive(v, String(ev.data));
  ws.onclose = () => {
    if (v.ws !== ws) return;
    stopThinking(v);
    updateFlags();
    if (state.restarting) return;
    // Tự nối lại, giãn dần: 1s, 2s, 4s... tối đa 15s.
    const delay = Math.min(15000, 1000 * 2 ** v.retry++);
    if (v.retry === 1) addMessage(v, "sys", "Mất kết nối, đang thử nối lại…");
    setTimeout(() => { if (v.ws === ws && state.views.get(v.name) === v) connect(v); }, delay);
  };
}

function disconnect(v) {
  const ws = v.ws;
  v.ws = null;
  if (ws) ws.close(1000, "bye");
}

/** Server gửi văn bản thô. "Error: ..." là lỗi (vd API LLM báo lỗi), "Agent x is not active." là cảnh báo. */
function classify(text) {
  const trimmed = text.trim();
  if (/^error\b\s*:/i.test(trimmed) || /^lỗi\b\s*:/i.test(trimmed)) return "error";
  try {
    const j = JSON.parse(trimmed);
    if (j && typeof j === "object" && (j.type === "error" || typeof j.error === "string")) return "error";
  } catch (_) { /* không phải JSON */ }
  if (/^Agent .+ is not active\.?$/.test(trimmed)) return "warn";
  return "agent";
}

function receive(v, text) {
  stopThinking(v);
  const kind = classify(text);
  if (kind === "error") addMessage(v, "error", text.replace(/^error\s*:\s*/i, ""), "Lỗi");
  else if (kind === "warn") addMessage(v, "warn", `${text} Bấm "Kích hoạt" ở góc trên để bật agent này.`, "Chưa kích hoạt");
  else addMessage(v, "agent", text, v.name);
  if (state.selected !== v.name || !document.hasFocus()) { v.unread++; updateFlags(); }
  if (kind === "warn") loadAgents().catch(() => {});
}

function send(v) {
  const text = v.input.value.trim();
  if (!text) return;
  if (!v.ws || v.ws.readyState !== WebSocket.OPEN) {
    addMessage(v, "error", "Chưa nối được tới server, tin chưa được gửi.", "Lỗi");
    return;
  }
  v.ws.send(text);
  v.input.value = "";
  addMessage(v, "me", text, "Bạn");
  startThinking(v);
}

function startThinking(v) {
  stopThinking(v);
  v.thinking = el("li", "thinking", `${v.name} đang xử lý`);
  v.log.append(v.thinking);
  scrollDown(v);
}

function stopThinking(v) {
  if (v.thinking) { v.thinking.remove(); v.thinking = null; }
}

function addMessage(v, kind, text, who) {
  const li = el("li", `msg ${kind}`);
  if (kind !== "sys") li.append(el("span", "meta", `${who || ""} · ${now()}`));
  li.append(document.createTextNode(text));
  if (v.thinking) v.log.insertBefore(li, v.thinking); else v.log.append(li);
  scrollDown(v);
}

function scrollDown(v) { v.log.scrollTop = v.log.scrollHeight; }

// ---------------------------------------------------------------- Luồng tin giữa agent

async function pollTraffic() {
  let list;
  try { list = await api("/messages?limit=40"); } catch (_) { return; }
  const ol = $("#traffic");
  if (!list.length) {
    const hint = typeof RS !== "undefined" && RS.board && !state.review
      ? "Chưa có tin nào giữa các agent. Thử nhắn PI một hướng nghiên cứu, vd \"Làm mát bức xạ cho mái nhà ở TP.HCM có làm thành sản phẩm được không?\"."
      : state.review
      ? "Chưa có tin nào giữa các agent. Thử nhắn Author: \"Viết app quản lý sinh viên\"."
      : "Chưa có tin nào giữa các agent. Thử nhắn dispatcher: \"Toilet nhà tôi bị tắc\".";
    if (!ol.children.length) ol.append(el("li", "empty", hint));
    return;
  }
  logPeerMessages(list);
  const fresh = new Set(list.map((m) => m.message_id).filter((id) => !state.seenMessages.has(id)));
  ol.replaceChildren();
  for (const m of list) {
    const li = el("li", fresh.has(m.message_id) && state.seenMessages.size ? "fresh" : "");
    const route = el("div", "route");
    route.append(el("span", roleOf(m.sender), m.sender), el("span", "arrow", "→"), el("span", roleOf(m.recipient), m.recipient));
    li.append(el("span", "state", m.state), route, el("div", "payload", m.payload));
    li.style.borderLeftColor = roleOf(m.sender) === "orchestrator" ? "var(--orch)" : "var(--expert)";
    ol.append(li);
  }
  for (const id of list.map((m) => m.message_id)) state.seenMessages.add(id);
}

/** Ghi tin giữa agent vào tab của người gửi (→) và người nhận (←), theo thứ tự thời gian. */
function logPeerMessages(list) {
  const fresh = list.filter((m) => !state.loggedMessages.has(m.message_id)).sort((a, b) => a.timestamp - b.timestamp);
  for (const m of fresh) {
    state.loggedMessages.add(m.message_id);
    const from = state.views.get(m.sender);
    const to = state.views.get(m.recipient);
    const at = new Date(m.timestamp * 1000).toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit", second: "2-digit" });
    if (from) addPeer(from, "out", `Gửi ${m.recipient}`, m.payload, at);
    if (to) addPeer(to, "in", `Từ ${m.sender}`, m.payload, at);
  }
}

function addPeer(v, dir, who, text, at) {
  const li = el("li", `msg peer ${dir}`);
  li.append(el("span", "meta", `${dir === "out" ? "→" : "←"} ${who} · ${at}`), document.createTextNode(text));
  if (v.thinking) v.log.insertBefore(li, v.thinking); else v.log.append(li);
  scrollDown(v);
}

// ---------------------------------------------------------------- Code review (bộ dev team)

const REVIEW_STATUS = {
  idle: "chưa bắt đầu", in_review: "đang review", changes_requested: "cần sửa", approved: "✓ cả team approve",
};
const VERDICT_MARK = { APPROVE: "✓", REQUEST_CHANGES: "✗" };

async function pollReview() {
  let r;
  try {
    const res = await fetch("/api/devteam/review");
    if (res.status === 404) { showReview(null); return; }
    r = await res.json();
  } catch (_) { return; }
  showReview(r);
}

function showReview(r) {
  state.review = r;
  document.body.classList.toggle("has-review", !!r);
  $("#review").classList.toggle("hidden", !r);
  if (!r) { $("#pr-btn").classList.add("hidden"); closePr(); return; }
  const box = $("#review");
  box.className = `review ${r.status}`;
  $("#review-status").textContent = REVIEW_STATUS[r.status] || r.status;
  const latest = r.versions[r.versions.length - 1];
  const author = $("#review-author");
  author.replaceChildren(el("b", null, r.author.name), document.createTextNode(` · ${r.author.llm}`));
  if (latest) author.append(document.createTextNode(` · StudentApp v${latest.version} · ${latest.reviews.length}/${r.reviewers.length} đã review`));

  const grid = $("#review-grid");
  grid.replaceChildren();
  const head = el("tr");
  head.append(el("th", null, "Reviewer"));
  for (const v of r.versions) head.append(el("th", null, `v${v.version}`));
  if (!r.versions.length) head.append(el("th", null, "–"));
  grid.append(head);
  for (const rv of r.reviewers) {
    const tr = el("tr");
    const who = el("td", "who");
    who.append(el("span", "n", rv.name), el("span", "l", rv.llm));
    tr.append(who);
    for (const v of r.versions) {
      const review = v.reviews.find((x) => x.reviewer === rv.name);
      const td = el("td");
      const key = `${r.review_id}:v${v.version}:${rv.name}`;
      let chip;
      if (review) {
        chip = el("span", `chip ${review.verdict}`, VERDICT_MARK[review.verdict] || "?");
        chip.title = review.comments;
        if (!state.reviewSeen.has(key) && state.reviewSeen.size) chip.classList.add("fresh");
        state.reviewSeen.add(key);
      } else {
        chip = el("span", `chip ${v === latest ? "wait" : ""}`, "…");
        chip.title = "Chưa review";
      }
      td.append(chip);
      tr.append(td);
    }
    if (!r.versions.length) tr.append(el("td", null, ""));
    grid.append(tr);
  }
  $("#review-open").disabled = !latest;
  $("#pr-btn").classList.remove("hidden");
  announceVersions(r);
  renderPr();
}

// ---------------------------------------------------------------- PR view: code + diff + comment theo dòng

/** "[L12] ..." hoặc "[L12-14] ..." → {from, to, text}; dòng không có [L..] là comment chung. */
function parseComments(text) {
  return text.split("\n").filter((l) => l.trim()).map((line) => {
    const m = /^\s*\[L(\d+)(?:\s*-\s*L?(\d+))?\]\s*(.*)$/.exec(line);
    return m ? { from: +m[1], to: +(m[2] || m[1]), text: m[3] } : { from: null, to: null, text: line.trim() };
  });
}

/** Diff theo dòng (LCS): [{type: "same"|"add"|"del", text, oldNo, newNo}]. Code chỉ vài trăm dòng nên O(n·m) là đủ. */
function diffLines(a, b) {
  const n = a.length, m = b.length;
  const dp = Array.from({ length: n + 1 }, () => new Uint16Array(m + 1));
  for (let i = n - 1; i >= 0; i--) for (let j = m - 1; j >= 0; j--)
    dp[i][j] = a[i] === b[j] ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
  const out = [];
  let i = 0, j = 0;
  while (i < n || j < m) {
    if (i < n && j < m && a[i] === b[j]) { out.push({ type: "same", text: b[j], oldNo: i + 1, newNo: j + 1 }); i++; j++; }
    else if (j < m && (i >= n || dp[i][j + 1] >= dp[i + 1][j])) { out.push({ type: "add", text: b[j], newNo: j + 1 }); j++; }
    else { out.push({ type: "del", text: a[i], oldNo: i + 1 }); i++; }
  }
  return out;
}

function prVersion() {
  const r = state.review;
  if (!r || !r.versions.length) return null;
  return r.versions.find((v) => v.version === state.codeVersion) || r.versions[r.versions.length - 1];
}

function openPr(version) {
  if (!state.review || !state.review.versions.length) return;
  state.codeVersion = version === undefined ? null : version;
  if (typeof closeResearch === "function") closeResearch();
  document.body.classList.add("pr-open");
  $("#prview").classList.remove("hidden");
  state.prKey = "";
  renderPr();
}

function closePr() {
  document.body.classList.remove("pr-open");
  $("#prview").classList.add("hidden");
}

function commentBox(rv, review, c, fresh) {
  const box = el("div", `cmt ${review.verdict}${fresh ? " fresh" : ""}`);
  const who = el("span", "who", `${rv.name} · ${rv.llm}${c.from ? ` · dòng ${c.from}${c.to !== c.from ? `–${c.to}` : ""}` : ""}`);
  who.append(el("span", "v", review.verdict === "APPROVE" ? "✓ APPROVE" : "✗ REQUEST CHANGES"));
  box.append(who, document.createTextNode(c.text));
  return box;
}

function renderPr() {
  if ($("#prview").classList.contains("hidden")) return;
  const r = state.review;
  const cur = prVersion();
  if (!r || !cur) return;
  const prev = r.versions.find((v) => v.version === cur.version - 1);
  const diff = state.diffMode && !!prev;
  const key = JSON.stringify([r.review_id, cur.version, cur.reviews, diff, r.versions.length]);
  if (key === state.prKey) return;
  state.prKey = key;

  // Tab phiên bản: đỏ = có người yêu cầu sửa, xanh = cả team approve.
  const tabs = $("#pr-versions");
  tabs.replaceChildren();
  for (const v of r.versions) {
    const done = v.reviews.length === r.reviewers.length;
    const ok = done && v.reviews.every((x) => x.verdict === "APPROVE");
    const changes = v.reviews.some((x) => x.verdict === "REQUEST_CHANGES");
    const b = el("button", `btn ghost small ${v === cur ? "on" : ""} ${ok ? "APPROVED" : changes ? "CHANGES" : ""}`, `v${v.version}${ok ? " ✓" : changes ? " ✗" : ""}`);
    b.type = "button";
    b.addEventListener("click", () => { state.codeVersion = v.version; renderPr(); });
    tabs.append(b);
  }
  $("#pr-title").textContent = `StudentApp v${cur.version}`;
  $("#pr-mode").textContent = state.diffMode ? "Xem toàn bộ code" : "Diff với bản trước";
  $("#pr-mode").disabled = !prev;
  const changes = $("#pr-changes");
  changes.replaceChildren(el("b", null, `${r.author.name} (${r.author.llm}) viết v${cur.version}: `), document.createTextNode(cur.changes));

  // Comment: gắn theo dòng kết thúc của khoảng [Lfrom-to]; comment không có số dòng lên đầu.
  const byLine = new Map();
  const highlighted = new Set();
  const general = $("#pr-general");
  general.replaceChildren();
  let firstFresh = null;
  for (const rv of r.reviewers) {
    const review = cur.reviews.find((x) => x.reviewer === rv.name);
    if (!review) continue;
    parseComments(review.comments).forEach((c, i) => {
      const ckey = `${r.review_id}:${cur.version}:${rv.name}:${i}`;
      const fresh = !state.seenComments.has(ckey) && state.seenComments.size > 0;
      state.seenComments.add(ckey);
      const box = commentBox(rv, review, c, fresh);
      if (fresh && !firstFresh) firstFresh = box;
      if (c.from) {
        for (let n = c.from; n <= c.to; n++) highlighted.add(n);
        if (!byLine.has(c.to)) byLine.set(c.to, []);
        byLine.get(c.to).push(box);
      } else {
        const li = el("li");
        li.append(box);
        general.append(li);
      }
    });
  }

  const lines = cur.code.split("\n");
  const rows = diff ? diffLines(prev.code.split("\n"), lines) : lines.map((t, i) => ({ type: "same", text: t, oldNo: null, newNo: i + 1 }));
  const code = $("#pr-code");
  code.replaceChildren();
  for (const row of rows) {
    const cls = ["ln", row.type === "same" ? "" : row.type];
    if (row.newNo && highlighted.has(row.newNo)) cls.push("hl");
    if (/^\/\/ =====/.test(row.text)) cls.push("file");
    const div = el("div", cls.join(" ").trim());
    div.append(
      el("span", "no old", diff && row.oldNo ? String(row.oldNo) : ""),
      el("span", "no new", row.newNo ? String(row.newNo) : ""),
      el("span", "sign", row.type === "add" ? "+" : row.type === "del" ? "−" : " "),
      el("span", "src", row.text || " ")
    );
    code.append(div);
    if (row.newNo && byLine.has(row.newNo)) for (const box of byLine.get(row.newNo)) code.append(box);
  }
  if (firstFresh) firstFresh.scrollIntoView({ block: "center", behavior: "smooth" });
}

/** Mỗi khi Author đẩy phiên bản mới: ghi một tin vào tab Author, bấm vào để mở code bản đó. */
function announceVersions(r) {
  const author = state.views.get(r.author.name);
  for (const v of r.versions) {
    const key = `${r.review_id}:v${v.version}`;
    if (state.announcedVersions.has(key)) continue;
    state.announcedVersions.add(key);
    const prev = r.versions.find((x) => x.version === v.version - 1);
    const n = v.code.split("\n").length;
    let stat = `${n} dòng`;
    if (prev) {
      const d = diffLines(prev.code.split("\n"), v.code.split("\n"));
      stat = `+${d.filter((x) => x.type === "add").length} −${d.filter((x) => x.type === "del").length} dòng so với v${prev.version}`;
    }
    if (author) {
      const li = el("li", "msg agent code-note");
      li.append(el("span", "meta", `${r.author.name} · submit_code · ${now()}`),
        document.createTextNode(`📝 Đã viết StudentApp v${v.version} (${stat}). Bấm để xem code và comment.`));
      li.append(el("pre", null, v.code.split("\n").slice(0, 9).join("\n")));
      li.addEventListener("click", () => openPr(v.version));
      if (author.thinking) author.log.insertBefore(li, author.thinking); else author.log.append(li);
      scrollDown(author);
    }
  }
}

// ---------------------------------------------------------------- Trạng thái server

async function pollHealth() {
  const pill = $("#server-pill");
  try {
    await api("/health");
    pill.className = "pill ok";
    $("span", pill).textContent = "Server: online";
    return true;
  } catch (_) {
    pill.className = "pill bad";
    $("span", pill).textContent = state.restarting ? "Đang khởi động lại…" : "Server: offline";
    return false;
  }
}

function showRunning(running) {
  const llm = running.llm + (running.model ? ` · ${running.model}` : "");
  $("#llm-pill").textContent = `LLM: ${llm} · bộ agent: ${running.example}`;
  const banner = $("#banner");
  if (running.startup_error) {
    banner.textContent = `⚠ Cấu hình đã lưu không khởi động được: ${running.startup_error}. Server đang tạm chạy bằng LLM giả lập (fake). Mở Settings để sửa.`;
    banner.classList.remove("hidden");
    document.body.classList.add("has-banner");
  } else {
    banner.classList.add("hidden");
    document.body.classList.remove("has-banner");
  }
}

// ---------------------------------------------------------------- Settings

const SOURCE_LABEL = { ui: "Settings", env: "Biến môi trường", dotenv: ".env", default: "Mặc định" };

async function loadSettings() {
  state.settings = await api("/api/settings");
  showRunning(state.settings.running);
  return state.settings;
}

function renderSettings(s) {
  $("#settings-file").textContent = s.file;
  const form = $("#settings-form");
  form.replaceChildren();
  const groups = new Map();
  for (const f of s.fields) {
    if (!groups.has(f.group)) {
      const fs = el("fieldset");
      fs.append(el("legend", null, f.group));
      groups.set(f.group, fs);
      form.append(fs);
    }
    groups.get(f.group).append(settingRow(f));
  }
  $("#settings-msg").textContent = "";
}

function settingRow(f) {
  const row = el("div", "field");
  row.dataset.key = f.key;
  row.dataset.kind = f.kind;
  const id = `set-${f.key}`;
  const label = el("label", null, f.label);
  label.htmlFor = id;
  label.append(el("span", "key", f.key));

  let input;
  if (f.kind === "choice") {
    input = el("select");
    const opts = f.options.includes(f.value) || !f.value ? f.options : [f.value, ...f.options];
    for (const o of opts) {
      const opt = el("option", null, o === "" ? "(bỏ trống)" : o);
      opt.value = o;
      input.append(opt);
    }
    input.value = f.is_set ? f.value : (f.options.includes(f.fallback) ? f.fallback : "");
  } else {
    input = el("input");
    input.type = f.kind === "secret" ? "password" : "text";
    if (f.kind === "secret") {
      input.placeholder = f.is_set ? `${f.value} (để trống = giữ nguyên)` : "chưa đặt";
      input.autocomplete = "new-password";
    } else {
      input.value = f.value;
      input.placeholder = f.fallback ? `mặc định: ${f.fallback}` : "(bỏ trống)";
    }
  }
  input.id = id;
  row.dataset.initial = input.value;
  input.addEventListener("input", () => row.classList.toggle("changed", input.value !== row.dataset.initial));

  const src = el("span", `src ${f.source}`, SOURCE_LABEL[f.source] || f.source);
  src.title = "Giá trị đang dùng lấy từ đâu";
  const reset = el("button", "btn ghost small reset", "↺");
  reset.type = "button";
  reset.title = f.source === "ui" ? "Bỏ giá trị chọn ở đây, quay về .env" : "Đang không ghi đè";
  reset.disabled = f.source !== "ui";
  reset.addEventListener("click", () => {
    row.dataset.reset = "1";
    row.classList.add("changed");
    src.textContent = "sẽ về .env";
    reset.disabled = true;
  });
  row.append(label, input, src, reset);
  if (f.help) row.append(el("div", "help", f.help));
  return row;
}

function collectChanges() {
  const changes = {};
  for (const row of document.querySelectorAll("#settings-form .field")) {
    const key = row.dataset.key;
    const input = $("input, select", row);
    if (row.dataset.reset === "1") { changes[key] = null; continue; }
    if (row.dataset.kind === "secret") { if (input.value.trim()) changes[key] = input.value.trim(); continue; }
    if (input.value !== row.dataset.initial) changes[key] = input.value;
  }
  return changes;
}

async function saveSettings() {
  const msg = $("#settings-msg");
  const btn = $("#settings-save");
  const changes = collectChanges();
  if (!Object.keys(changes).length) { msg.textContent = "Chưa có thay đổi nào."; return; }
  btn.disabled = true;
  try {
    msg.textContent = "Đang lưu…";
    await api("/api/settings", { method: "PUT", body: JSON.stringify(changes) });
    msg.textContent = "Đã lưu. Đang khởi động lại server…";
    await restartServer();
    await loadSettings();
    renderSettings(state.settings);
    msg.textContent = state.settings.running.startup_error ? "Khởi động lại xong nhưng cấu hình có lỗi, xem dòng cam phía trên." : "Đã áp dụng cấu hình mới.";
  } catch (e) {
    msg.textContent = `Lỗi: ${e.message}`;
  } finally {
    btn.disabled = false;
  }
}

async function restartServer() {
  state.restarting = true;
  for (const v of state.views.values()) { stopThinking(v); disconnect(v); addMessage(v, "sys", "Server đang khởi động lại với cấu hình mới…"); }
  updateFlags();
  const before = state.settings && state.settings.running.started_at;
  await api("/api/settings/restart", { method: "POST" });
  // Chờ tới khi server MỚI trả lời (started_at đổi), không nhầm với server cũ chưa kịp tắt.
  for (let i = 0; i < 120; i++) {
    await new Promise((r) => setTimeout(r, 700));
    pollHealth();
    const s = await api("/api/settings").catch(() => null);
    if (s && s.running.started_at !== before) { state.settings = s; break; }
  }
  await pollHealth();
  state.restarting = false;
  for (const v of state.views.values()) v.retry = 0;
  await loadAgents();
  for (const v of state.views.values()) if (!v.ws) connect(v);
  state.seenMessages.clear();
  pollReview();
}

function openSettings() {
  loadSettings().then(renderSettings).catch((e) => { $("#settings-msg").textContent = `Lỗi: ${e.message}`; });
  $("#settings").classList.remove("hidden");
}

// ---------------------------------------------------------------- Khởi động

function toggleSplit() {
  state.split = !state.split;
  $("#panels").classList.toggle("split", state.split);
  $("#layout-btn").classList.toggle("on", state.split);
  $("#layout-btn").textContent = state.split ? "▣ Một tab" : "⊞ Song song";
  if (state.split) for (const v of state.views.values()) scrollDown(v);
}

async function main() {
  $("#layout-btn").addEventListener("click", toggleSplit);
  $("#settings-btn").addEventListener("click", openSettings);
  $("#settings-close").addEventListener("click", () => $("#settings").classList.add("hidden"));
  $("#settings").addEventListener("click", (e) => { if (e.target.id === "settings") $("#settings").classList.add("hidden"); });
  $("#settings-save").addEventListener("click", saveSettings);
  $("#review-open").addEventListener("click", () => openPr());
  $("#pr-btn").addEventListener("click", () => (document.body.classList.contains("pr-open") ? closePr() : openPr()));
  $("#pr-close").addEventListener("click", closePr);
  $("#pr-mode").addEventListener("click", () => { state.diffMode = !state.diffMode; renderPr(); });
  document.addEventListener("keydown", (e) => { if (e.key === "Escape") $("#settings").classList.add("hidden"); });
  window.addEventListener("focus", () => { const v = state.views.get(state.selected); if (v) { v.unread = 0; updateFlags(); } });
  if (new URLSearchParams(location.search).get("split") === "1") toggleSplit();

  await pollHealth();
  await loadSettings().catch(() => {});
  await loadAgents().catch((e) => { $("#panels").append(el("p", "hint", `Không tải được danh sách agent: ${e.message}`)); });
  await pollReview();
  pollTraffic();
  setInterval(() => { if (!state.restarting) { pollHealth(); pollTraffic(); pollReview(); } }, 1500);
  setInterval(() => { if (!state.restarting) loadAgents().catch(() => {}); }, 4000);
}

main();
