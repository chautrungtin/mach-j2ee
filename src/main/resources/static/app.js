import icons from "./icons.js";
import { operations } from "./operations.js";
const $ = (s) => document.querySelector(s),
  app = $("#app"),
  popup = $("#popup");
const esc = (s) =>
  String(s ?? "").replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
const icon = (n, size = 18) =>
  `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${icons[n] || ""}</svg>`;
const avatar = (p) =>
  `<span class="ava tone${(p?.id || 0) % 5}">${esc(
    p?.name
      .trim()
      .split(/\s+/)
      .slice(-2)
      .map((x) => x[0])
      .join("")
      .toUpperCase(),
  )}</span>`;
const date = (d) => d.split("-").reverse().join("/"),
  money = (n) => n.toLocaleString("vi-VN") + " ₫";
const today = () =>
  new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Ho_Chi_Minh" }).format(
    new Date(),
  );
const pages = {
  home: ["Tổng quan", "layout-dashboard"],
  projects: ["Dự án", "folders", "dự án"],
  tasks: ["Công việc", "list-checks", "công việc"],
  people: ["Nhân sự", "users", "thành viên"],
  risks: ["Rủi ro", "triangle-alert", "rủi ro"],
  costs: ["Chi phí", "wallet", "khoản chi"],
  events: ["Nhật ký", "history"],
};
const states = {
  projects: { ACTIVE: "Đang thực hiện", PAUSED: "Tạm dừng", DONE: "Hoàn tất" },
  tasks: {
    TODO: "Cần làm",
    DOING: "Đang làm",
    REVIEW: "Chờ duyệt",
    DONE: "Hoàn tất",
  },
  risks: { OPEN: "Đang mở", MITIGATING: "Đang xử lý", CLOSED: "Đã đóng" },
};
let session,
  data,
  page = "home",
  projectId = 0,
  timer,
  admin;
const logo =
  '<div class="brand"><img src="logo.svg" width="36" alt="">Mạch</div>';
const btn = (act, name, title) =>
  `<button data-act="${act}" aria-label="${title}" title="${title}" class="tool">${icon(name, 20)}</button>`;
function toast(msg) {
  const box = $("#toast");
  box.textContent = msg;
  box.classList.add("show");
  clearTimeout(timer);
  timer = setTimeout(() => box.classList.remove("show"), 3800);
}
async function api(url, method = "GET", body) {
  const headers = {};
  if (method != "GET") headers["X-CSRF-TOKEN"] = session.csrf;
  if (body && !(body instanceof URLSearchParams)) {
    headers["Content-Type"] = "application/json";
    body = JSON.stringify(body);
  }
  const res = await fetch(url, { method, body, headers });
  if (!res.ok) {
    if (res.status === 401 && session?.user) location.reload();
    throw Error(
      (await res.json().catch(() => ({}))).message ||
        {
          401: "Tên đăng nhập hoặc mật khẩu chưa đúng.",
          403: "Hãy đăng nhập lại hoặc kiểm tra quyền thao tác.",
        }[res.status] ||
        "Không thể hoàn thành yêu cầu. Hãy thử lại.",
    );
  }
  return res.status !== 204 ? res.json() : null;
}
function login() {
  app.innerHTML = `<div class="login"><section>${logo}<h1>Cùng đội ngũ<br>giữ nhịp dự án.</h1><p>Theo dõi công việc, nguồn lực và chi phí.</p><div class="art">${[4, 1, 7, 3, 6].map((x, i) => `<i style="margin-left:${x * 6}%;width:${25 + x * 3}%;opacity:${1 - i * 0.1}"></i>`).join("")}</div></section><form><h1>Đăng nhập</h1><label>Tài khoản<input required name="username" autocomplete="username" autofocus></label><label>Mật khẩu<input required type="password" name="password" autocomplete="current-password"></label><p role="alert"></p><button class="primary">Đăng nhập ${icon("arrow-right")}</button>${session.demo ? `<div class="sample">Dữ liệu thực hành · Chọn vai trò để đăng nhập${["Quản trị", "Thành viên", "Chỉ xem"].map((x, i) => `<button type="button" data-role="${["admin", "member", "viewer"][i]}">${x}</button>`).join("")}</div>` : ""}</form></div>`;
  const f = $("form");
  f.onclick = (e) => {
    if (e.target.dataset.role) {
      f.username.value = e.target.dataset.role;
      f.password.value = "DuAn@2026";
      f.requestSubmit();
    }
  };
  f.onsubmit = async (e) => {
    e.preventDefault();
    try {
      await api("/login", "POST", new URLSearchParams(new FormData(f)));
      await boot();
    } catch (err) {
      f.querySelector("p").textContent = err.message;
    }
  };
}
async function boot() {
  session = await api("/api/session");
  if (!session.user) return login();
  admin = session.role === "ADMIN";
  data = await api("/api/data");
  app.innerHTML = `<aside>${logo}<small>KHÔNG GIAN LÀM VIỆC</small><nav>${Object.entries(
    pages,
  )
    .map(
      ([k, [label, n]]) =>
        `<a href="#${k}" data-nav="${k}">${icon(n, 19)}${label}</a>`,
    )
    .join(
      "",
    )}</nav><footer><button data-act="help">${icon("circle-help")}Hướng dẫn</button><div>${avatar({ name: session.user })}<span>${esc(session.user)}<small>${{ ADMIN: "Quản trị viên", MEMBER: "Thành viên", VIEWER: "Chỉ xem" }[session.role]}</small></span>${btn("logout", "log-out", "Đăng xuất")}</div></footer></aside><div id="shade" data-act="menu"></div><div class="workspace"><header>${btn("menu", "menu", "Điều hướng")}<button data-act="search">${icon("search")} Tìm kiếm nhanh <kbd>⌘ K</kbd></button><span class="grow"></span>${icon("calendar-days")}<span>${date(today())}</span>${btn("refresh", "refresh-cw", "Tải dữ liệu mới")}${btn("bell", "bell", "Việc quá hạn")}</header><main></main></div>`;
  route();
}
function route() {
  if (!session?.user || !$("main")) return;
  const [k, id] = location.hash.slice(1).split("/");
  page = Object.hasOwn(pages, k) ? k : "home";
  projectId = data.projects.some((x) => x.id === +id) ? +id : 0;
  app.classList.remove("opened");
  popup.close();
  render();
  window.scrollTo(0, 0);
}
window.onhashchange = route;
const canEdit = (k) => admin || (k === "tasks" && session.role === "MEMBER");
function render() {
  document
    .querySelectorAll("nav a")
    .forEach((a) => a.classList.toggle("active", a.dataset.nav === page));
  const [label, , item] = pages[page],
    filter = ["tasks", "people", "risks", "costs"].includes(page);
  document.title = label + " · Mạch";
  const context = {
    data,
    projectId,
    edit,
    save,
    esc,
    icon,
    money,
    avatar,
    date,
    rerender: render,
    canCreate: admin,
    canEdit: canEdit(page),
  };
  const body =
    page === "home"
      ? home()
      : page === "projects"
        ? projects()
        : page === "events"
          ? historyList()
          : operations(page, context);
  $("main").innerHTML =
    `<div class="heading"><h1>${page === "home" ? "Tổng quan dự án" : label}</h1>${filter ? `<select id="scope" aria-label="Lọc dự án"><option value="">Tất cả dự án</option>${options(data.projects, projectId)}</select>` : ""}<div class="grow"></div>${page === "home" || page === "events" ? "" : btn("export", "download", "Xuất CSV")}${admin && page !== "events" ? `<button class="primary" data-add="${item ? page : "projects"}">${icon("plus")} ${item ? "Thêm " + item : "Tạo dự án"}</button>` : ""}</div>${body}`;
  if (filter)
    $("#scope").onchange = (e) =>
      (location.hash = page + (e.target.value ? "/" + e.target.value : ""));
}
const pct = (a, b) => (b ? Math.round((a / b) * 100) : 0);
const sum = (rows, key) => rows.reduce((s, t) => s + t[key], 0);
const scoped = (list, id) => list.filter((r) => !id || r.projectId === id);
const late = (t) => t.status !== "DONE" && t.end < today();
const shortMoney = (n) =>
  n >= 1e6
    ? (n / 1e6).toLocaleString("vi-VN", { maximumFractionDigits: 1 }) + " tr"
    : money(n);
function home() {
  const { projects: ps, tasks: ts, risks, costs } = data;
  const total = sum(ps, "budget"),
    paid = sum(costs, "amount"),
    done = ts.filter((t) => t.status === "DONE").length;
  const open = risks.filter((r) => r.status !== "CLOSED");
  const metrics = [
    [
      "projects",
      "folders",
      "Dự án đang chạy",
      ps.filter((p) => p.status === "ACTIVE").length,
      `${ps.length} dự án trong danh mục`,
    ],
    [
      "tasks",
      "circle-check",
      "Việc hoàn tất",
      `${done}<small> / ${ts.length}</small>`,
      `${ts.filter(late).length} việc quá hạn`,
    ],
    [
      "costs",
      "wallet",
      "Đã chi",
      shortMoney(paid),
      total ? `${pct(paid, total)}% ngân sách` : "Chưa có ngân sách",
    ],
    [
      "risks",
      "triangle-alert",
      "Rủi ro chưa đóng",
      open.length,
      `${open.filter((r) => r.impact * r.probability >= 15).length} rủi ro từ 15 điểm`,
    ],
  ];
  let angle = 0;
  const slices = Object.entries(states.tasks).map(([k, v], i) => {
    const count = ts.filter((t) => t.status === k).length,
      color = ["#dce3ef", "#6262ed", "#ffba5c", "#16b89a"][i],
      from = angle;
    angle += (360 * count) / (ts.length || 1);
    return { v, count, color, arc: `${color} ${from}deg ${angle}deg` };
  });
  return `<div class="metrics">${metrics.map(([url, n, l, v, s], i) => `<a class="panel tone${i}" href="#${url}"><span><i>${icon(n, 20)}</i>${l}</span><strong>${v}</strong><small>${s}</small></a>`).join("")}</div>
 <div class="dash"><section class="panel"><div class="line"><h2>Tiến độ từng dự án</h2><a href="#projects">Xem tất cả ${icon("arrow-up-right", 16)}</a></div>
 ${
   ps
     .slice(0, 6)
     .map((p, i) => {
       const group = scoped(ts, p.id),
         percent = pct(
           group.filter((t) => t.status === "DONE").length,
           group.length,
         );
       return `<a class="pRow tone${i % 5}" href="#tasks/${p.id}"><i>${esc(p.code.slice(0, 3))}</i><b>${esc(p.name)}</b><div><div style="width:${percent}%"></div></div><strong>${percent}%</strong></a>`;
     })
     .join("") || "Chưa có dự án."
 }</section>
 <section class="panel"><h2>Trạng thái công việc</h2><div class="ring" style="background:conic-gradient(${ts.length ? slices.map((x) => x.arc).join(",") : "#eee"})"><div><strong>${pct(done, ts.length)}%</strong>Hoàn tất</div></div><div class="legend">${slices.map((x) => `<span><i style="background:${x.color}"></i>${x.v}<b>${x.count}</b></span>`).join("")}</div></section></div>
 <section class="panel"><div class="line"><h2>Việc cần theo dõi</h2><a href="#tasks">Bảng công việc ${icon("arrow-up-right", 16)}</a></div>${taskRows(
   ts
     .filter((t) => t.status !== "DONE")
     .sort((a, b) => a.end.localeCompare(b.end))
     .slice(0, 6),
 )}</section>`;
}
function taskRows(ts) {
  return (
    ts
      .map(
        (t) =>
          `<button class="taskRow" data-edit="tasks:${t.id}"><b>${esc(t.title)}</b><span>${esc(data.projects.find((p) => p.id === t.projectId)?.code)}</span>${avatar(data.people.find((x) => x.id === t.personId))}<small>${states.tasks[t.status]}</small><span class="${late(t) ? "danger" : ""}">${date(t.end)}</span></button>`,
      )
      .join("") || "Không có công việc cần xử lý."
  );
}
function projects() {
  return `<div class="cards">${data.projects.map((p, i) => `<article class="panel tone${i % 5}"><div class="line"><i>${esc(p.code)}</i><small>${states.projects[p.status]}</small><button data-edit="projects:${p.id}" aria-label="Chi tiết dự án">${icon(admin ? "pencil" : "ellipsis")}</button></div><h2>${esc(p.name)}</h2><p>${esc(p.description)}</p><small>${date(p.start)} – ${date(p.end)}</small><p>Đã chi ${shortMoney(sum(scoped(data.costs, p.id), "amount"))} / ${shortMoney(p.budget)}</p><div class="line">${["tasks", "costs", "risks"].map((k) => `<a href="#${k}/${p.id}">${pages[k][0]} ${icon("chevron-right", 14)}</a>`).join("")}</div></article>`).join("") || "Tạo dự án đầu tiên để bắt đầu."}</div>`;
}
function historyList() {
  return `<section class="panel"><h2>100 thay đổi gần nhất</h2>${data.events.map((e) => `<div class="event"><b>${esc(e.actor)}</b><span>${esc(e.action)}</span><small>${new Date(e.date).toLocaleString("vi-VN")}</small></div>`).join("")}</section>`;
}
const labels = {
  code: "Mã dự án",
  name: "Tên",
  title: "Tiêu đề",
  description: "Mô tả",
  status: "Trạng thái",
  start: "Bắt đầu",
  end: "Kết thúc",
  budget: "Ngân sách (₫)",
  hours: "Giờ dự kiến",
  spent: "Giờ đã làm",
  personId: "Phụ trách",
  projectId: "Dự án",
  priority: "Ưu tiên",
  role: "Vị trí",
  capacity: "Giờ mỗi tuần",
  rate: "Đơn giá (₫/giờ)",
  probability: "Khả năng (1–5)",
  impact: "Tác động (1–5)",
  response: "Biện pháp ứng phó",
  category: "Danh mục",
  amount: "Số tiền (₫)",
  date: "Ngày chi",
};
const fields = {
  projects: "name code start end budget status description",
  tasks:
    "title projectId personId start end status priority hours spent description",
  people: "name role capacity rate",
  risks: "title projectId personId probability impact status response",
  costs: "title projectId category date amount",
};
const numbers =
  "budget hours spent personId projectId capacity rate probability impact amount".split(
    " ",
  );
const priority = { LOW: "Thấp", MEDIUM: "Vừa", HIGH: "Cao" };
const options = (arr, value) =>
  arr
    .map(
      ({ id, name }) =>
        `<option value="${esc(id)}" ${value == id ? "selected" : ""}>${esc(name)}</option>`,
    )
    .join("");
function modal(title, html) {
  popup.innerHTML = `<div class="line"><h2>${title}</h2>${btn("close", "x", "Đóng")}</div>${html}`;
  if (!popup.open) popup.showModal();
}
function edit(k, id = 0, defaults = {}) {
  const proj =
    data.projects.find((x) => x.id === (defaults.projectId || projectId)) ||
    data.projects[0];
  if (!id && ["tasks", "risks", "costs"].includes(k) && !proj)
    return toast("Hãy tạo dự án trước.");
  if (!id && ["tasks", "risks"].includes(k) && !data.people.length)
    return toast("Hãy thêm thành viên trước.");
  const now = today(),
    start =
      k === "tasks" && (now < proj.start || now > proj.end) ? proj.start : now;
  const record = id
    ? data[k].find((r) => r.id === +id)
    : {
        start,
        end: start,
        date: now,
        projectId: proj?.id,
        capacity: 40,
        rate: 0,
        budget: 0,
        hours: 8,
        spent: 0,
        probability: 3,
        impact: 3,
        priority: "MEDIUM",
        ...defaults,
      };
  const writable = canEdit(k);
  const input = (key) => {
    const value = record[key] ?? "",
      attr = `name="${key}" ${writable ? "" : "disabled"}`,
      v = esc(value);
    const map =
      key === "status" ? states[k] : key === "priority" ? priority : null;
    const rows = map
      ? Object.entries(map).map(([id, name]) => ({ id, name }))
      : key === "personId"
        ? data.people
        : key === "projectId"
          ? data.projects
          : null;
    const area = key === "response" || key === "description";
    const type = numbers.includes(key)
      ? "number"
      : ["date", "start", "end"].includes(key)
        ? "date"
        : "text";
    const extra =
      type === "number"
        ? `min="${["amount", "probability", "impact"].includes(key) ? 1 : 0}" max="${{ impact: 5, probability: 5, hours: 99999.99, spent: 99999.99, capacity: 168, rate: 999999999 }[key] || 999999999999999}" step="${["capacity", "hours", "spent"].includes(key) ? 0.01 : 1}"`
        : key === "code"
          ? 'pattern="[A-Z0-9_\\-]{1,24}" title="Dùng chữ in hoa, số, dấu gạch ngang hoặc gạch dưới"'
          : `maxlength="${{ title: 240, name: k === "people" ? 120 : 160 }[key] || 100}"`;
    return `<label class="${area || key === "title" ? "wide" : ""}">${labels[key]}${rows ? `<select required ${attr}>${options(rows, value)}</select>` : area ? `<textarea ${attr} maxlength="4000">${v}</textarea>` : `<input required ${attr} type="${type}" ${extra} value="${v}">`}</label>`;
  };
  modal(
    `${!id ? "Thêm" : writable ? "Chỉnh sửa" : "Chi tiết"} ${pages[k][2]}`,
    `<form id="editor">${fields[k].split(" ").map(input).join("")}<div class="wide danger" role="alert"></div>${writable ? `<div class="line wide">${admin && id ? '<button type="button" class="danger" id="remove">Xóa</button>' : ""}<span class="grow"></span><button data-act="close" type="button">Hủy</button><button class="primary">Lưu</button></div>` : ""}</form>`,
  );
  const f = $("#editor");
  if (!writable) return;
  if (k === "tasks") {
    const syncDates = () => {
      const p = data.projects.find((p) => p.id === +f.projectId.value);
      for (const el of [f.start, f.end]) {
        el.min = p.start;
        el.max = p.end;
        if (el.value < p.start || el.value > p.end) el.value = p.start;
      }
    };
    f.projectId.onchange = syncDates;
    syncDates();
  }
  if ($("#remove"))
    $("#remove").onclick = () => {
      if (
        confirm(
          `Xóa ${record.name || record.title}? Thao tác này không thể hoàn tác.`,
        )
      )
        save(k, record, true);
    };
  f.onsubmit = (e) => {
    e.preventDefault();
    const obj = Object.fromEntries(
      [...new FormData(f)].map(([key, val]) => [
        key,
        numbers.includes(key) ? +val : val.trim(),
      ]),
    );
    if (id) Object.assign(obj, { id: +id, version: record.version });
    save(k, obj);
  };
}
let busy = false;
async function save(k, row, remove = false) {
  if (busy) return;
  busy = true;
  let changed = false;
  try {
    await api(
      "/api/" +
        k +
        (row.id ? "/" + row.id : "") +
        (remove ? "?version=" + row.version : ""),
      remove ? "DELETE" : row.id ? "PUT" : "POST",
      remove ? null : row,
    );
    changed = true;
    popup.close();
    data = await api("/api/data");
    render();
    toast(remove ? "Đã xóa" : "Đã lưu thay đổi");
  } catch (err) {
    const box = $("#editor [role=alert]");
    if (popup.open && box) box.textContent = err.message;
    else
      toast(changed ? "Đã lưu. Hãy tải lại để xem dữ liệu mới." : err.message);
  } finally {
    busy = false;
  }
}
function search() {
  modal(
    "Tìm trong không gian làm việc",
    '<input id="query" placeholder="Nhập tên, mã hoặc từ khóa…" aria-label="Từ khóa"><div id="matches"></div>',
  );
  const normalize = (t) =>
    t
      .toLowerCase()
      .normalize("NFD")
      .replace(/\p{M}/gu, "")
      .replaceAll("đ", "d");
  const q = $("#query");
  q.focus();
  q.oninput = () => {
    const rows = Object.keys(fields).flatMap((k) =>
      data[k]
        .filter((r) =>
          normalize(Object.values(r).join(" ")).includes(
            normalize(q.value.trim()),
          ),
        )
        .map(
          (r) =>
            `<button class="match" data-edit="${k}:${r.id}">${esc(r.name || r.title)} <small>${pages[k][0]}</small></button>`,
        ),
    );
    $("#matches").innerHTML =
      rows.slice(0, 60).join("") || "<p>Không có kết quả phù hợp.</p>";
  };
  q.oninput();
}
function exportCsv() {
  const keys = fields[page].split(" ");
  const rows = ["tasks", "risks", "costs"].includes(page)
    ? scoped(data[page], projectId)
    : data[page];
  const cell = (v) =>
    '"' +
    String(v ?? "")
      .replace(/^\s*[=+\-@]/, "'$&")
      .replaceAll('"', '""') +
    '"';
  const content = [
    keys.map((k) => labels[k]),
    ...rows.map((r) =>
      keys.map((k) =>
        k === "personId"
          ? data.people.find((p) => p.id === r[k])?.name
          : k === "projectId"
            ? data.projects.find((p) => p.id === r[k])?.name
            : k === "status"
              ? states[page][r[k]]
              : k === "priority"
                ? priority[r[k]]
                : r[k],
      ),
    ),
  ];
  const a = document.createElement("a");
  a.href = URL.createObjectURL(
    new Blob(
      ["\uFEFF" + content.map((row) => row.map(cell).join(",")).join("\r\n")],
      { type: "text/csv;charset=utf-8" },
    ),
  );
  a.download = `Mach-${page}-${today()}.csv`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}
document.addEventListener("click", async (e) => {
  const b = e.target.closest("[data-act],[data-edit],[data-add],nav a");
  if (!b) return;
  const d = b.dataset;
  if (d.nav) app.classList.remove("opened");
  if (d.edit) {
    const [k, id] = d.edit.split(":");
    return edit(k, +id);
  }
  if (d.add) return edit(d.add);
  try {
    switch (d.act) {
      case "logout":
        await api("/logout", "POST");
        location.replace("/");
        break;
      case "menu":
        app.classList.toggle("opened");
        break;
      case "close":
        popup.close();
        break;
      case "search":
        search();
        break;
      case "export":
        exportCsv();
        break;
      case "refresh":
        data = await api("/api/data");
        route();
        toast("Đã cập nhật dữ liệu");
        break;
      case "bell":
        modal("Việc quá hạn", taskRows(data.tasks.filter(late)));
        break;
      case "help":
        modal(
          "Bắt đầu với Mạch",
          `<p>1. Quản trị viên tạo dự án, đặt ngân sách và thời hạn, sau đó thêm thành viên trong mục Nhân sự.</p><p>2. Mở Công việc, chọn dự án và thêm việc. Kéo thẻ sang cột mới hoặc mở thẻ để sửa trạng thái và số giờ đã làm.</p><p>3. Kiểm tra tải theo tuần, ghi nhận khoản chi và đánh giá rủi ro. Mở Nhật ký để xem ai vừa cập nhật.</p><p>Nhấn Ctrl K hoặc ⌘ K để tìm nhanh. Nhấn Esc để đóng cửa sổ. Nút tải lại lấy thay đổi từ các thành viên khác.</p><p>CSV bao gồm toàn bộ dữ liệu của phân hệ trong phạm vi dự án, nhân sự xuất toàn nhóm.</p>`,
        );
        break;
    }
  } catch (err) {
    toast(err.message);
  }
});
document.addEventListener("keydown", (e) => {
  if (
    session?.user &&
    (e.ctrlKey || e.metaKey) &&
    e.key.toLowerCase() === "k" &&
    !popup.open
  ) {
    e.preventDefault();
    search();
  }
  if (e.key === "Escape") app.classList.remove("opened");
});
boot().catch((e) => (app.textContent = e.message));
