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
  settings: null,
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
    if (!ol.children.length) ol.append(el("li", "empty", "Chưa có tin nào giữa các agent. Thử nhắn dispatcher: \"Toilet nhà tôi bị tắc\"."));
    return;
  }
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
  document.addEventListener("keydown", (e) => { if (e.key === "Escape") $("#settings").classList.add("hidden"); });
  window.addEventListener("focus", () => { const v = state.views.get(state.selected); if (v) { v.unread = 0; updateFlags(); } });
  if (new URLSearchParams(location.search).get("split") === "1") toggleSplit();

  await pollHealth();
  await loadSettings().catch(() => {});
  await loadAgents().catch((e) => { $("#panels").append(el("p", "hint", `Không tải được danh sách agent: ${e.message}`)); });
  pollTraffic();
  setInterval(() => { if (!state.restarting) { pollHealth(); pollTraffic(); } }, 1500);
  setInterval(() => { if (!state.restarting) loadAgents().catch(() => {}); }, 4000);
}

main();
