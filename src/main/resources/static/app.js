import { governance } from "./governance.js";
import { report } from "./report.js";
import { plans } from "./plans.js";
import { pm, pmLabel } from "./pm.js";
import icons from "./icons.js";
import {
  accountList,
  accountEditor,
  revoke,
  changePassword,
} from "./accounts.js";
import { operations, loadOperations } from "./operations.js";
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
  money = (n) => BigInt(n).toLocaleString("vi-VN") + " ₫";
const today = () =>
  new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Ho_Chi_Minh" }).format(
    new Date(),
  );
const pages = {
  home: ["Tổng quan", "layout-dashboard"],
  projects: ["Dự án", "folders", "dự án"],
  tasks: ["Công việc", "list-checks", "công việc"],
  plans: ["Kế hoạch", "chart-gantt"],
  pm: ["Hồ sơ dự án", "folder-kanban"],
  report: ["Báo cáo tuần", "chart-no-axes-combined"],
  people: ["Nhân sự", "users", "thành viên"],
  risks: ["Rủi ro", "triangle-alert", "rủi ro"],
  costs: ["Chi phí", "wallet", "khoản chi"],
  governance: ["Quản trị AI", "sliders-horizontal"],
  events: ["Nhật ký", "history"],
  accounts: ["Tài khoản", "shield-check", "tài khoản"],
};
const states = {
  costs: { PENDING: "Chờ duyệt", APPROVED: "Đã duyệt", REJECTED: "Từ chối" },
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
  '<div class="brand"><img src="logo.svg" width="42" alt=""><span>Quản lý Dự Án</span></div>';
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
  if (method !== "GET" && session?.showcase && !["/login", "/logout"].includes(url))
    throw Error("Bản xem thử chỉ cho phép đọc. Bạn có thể chạy bản cục bộ để lưu thay đổi.");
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
          429: "Thao tác quá nhiều lần. Vui lòng thử lại sau.",
          401: "Tên đăng nhập hoặc mật khẩu chưa đúng.",
          403: "Hãy đăng nhập lại hoặc kiểm tra quyền thao tác.",
        }[res.status] ||
        "Không thể hoàn thành yêu cầu. Hãy thử lại.",
    );
  }
  const text = await res.text();
  return text ? JSON.parse(text) : null;
}
const visible = (k) => admin || !["costs", "events", "accounts", "governance"].includes(k);
const visibleFields = (k) =>
  fields[k]
    .split(" ")
    .filter((key) => admin || !["budget", "rate"].includes(key));
const taskMap = new Map();
const remember = (rows) => rows.forEach((t) => taskMap.set(t.id, t));
let revision = 0;
async function loadData() {
  const next = await api("/api/data");
  taskMap.clear();
  remember(next.tasks);
  remember(next.focusTasks);
  next.costs ??= [];
  data = next;
}
async function refresh() {
  popup.close();
  await loadData();
  route();
  toast("Đã cập nhật dữ liệu");
}
popup.addEventListener("close", () => {
  if (!popup.open) popup.replaceChildren();
});
function login() {
  app.innerHTML = `<div class="login"><section>${logo}<h1>Cùng đội ngũ<br>giữ nhịp dự án.</h1><p>Theo dõi công việc, nguồn lực và chi phí.</p><div class="art">${[4, 1, 7, 3, 6].map((x, i) => `<i style="margin-left:${x * 6}%;width:${25 + x * 3}%;opacity:${1 - i * 0.1}"></i>`).join("")}</div></section><form><h1>Đăng nhập</h1><label>Tài khoản<input required name="username" autocomplete="username" autofocus></label><label>Mật khẩu<input required type="password" name="password" autocomplete="current-password"></label><p role="alert"></p><button class="primary">Đăng nhập ${icon("arrow-right")}</button>${session.demo ? `<div class="sample">${session.showcase ? "Demo chỉ đọc · Chọn Quản trị để xem đầy đủ" : "Dữ liệu thực hành · Chọn vai trò để đăng nhập"}${["Quản trị", "Thành viên", "Chỉ xem"].map((x, i) => `<button type="button" data-role="${["admin", "member", "viewer"][i]}">${x}</button>`).join("")}</div>` : ""}</form></div>`;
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
    if (f.hasAttribute("aria-busy")) return;
    const submit = f.querySelector(".primary");
    const idleLabel = submit.innerHTML;
    f.setAttribute("aria-busy", "true");
    f.querySelectorAll("button").forEach((button) => button.disabled = true);
    f.querySelector("p").textContent = "";
    submit.textContent = "Đang đăng nhập…";
    try {
      await api("/login", "POST", new URLSearchParams(new FormData(f)));
      await boot();
    } catch (err) {
      f.querySelector("p").textContent = err.message;
    } finally {
      f.removeAttribute("aria-busy");
      f.querySelectorAll("button").forEach((button) => button.disabled = false);
      submit.innerHTML = idleLabel;
    }
  };
}
async function boot() {
  session = await api("/api/session");
  if (!session.user) return login();
  admin = session.role === "ADMIN";
  await loadData();
  app.innerHTML = `<aside>${logo}<small>${session.showcase ? "BẢN DEMO · CHỈ ĐỌC" : "KHÔNG GIAN LÀM VIỆC"}</small><nav>${Object.entries(
    pages,
  )
    .filter(([k]) => visible(k))
    .map(
      ([k, [label, n]]) =>
        `<a href="#${k}" data-nav="${k}">${icon(n, 19)}${label}</a>`,
    )
    .join(
      "",
    )}</nav><footer><button data-act="password">${icon("lock-keyhole")}Đổi mật khẩu</button><button data-act="help">${icon("circle-help")}Hướng dẫn</button><div>${avatar({ name: session.user })}<span>${esc(session.user)}<small>${{ ADMIN: "Quản trị viên", MEMBER: "Thành viên", VIEWER: "Chỉ xem" }[session.role]}</small></span>${btn("logout", "log-out", "Đăng xuất")}</div></footer></aside><div id="shade" data-act="menu"></div><div class="workspace"><header>${btn("menu", "menu", "Điều hướng")}<button data-act="search">${icon("search")} Tìm kiếm nhanh <kbd>⌘ K</kbd></button><span class="grow"></span>${icon("calendar-days")}<span>${date(today())}</span>${btn("refresh", "refresh-cw", "Tải dữ liệu mới")}${btn("bell", "bell", "Việc quá hạn")}</header><main></main></div>`;
  route();
}
const narrow = matchMedia("(max-width:1020px)");
function toggleDrawer(open = false) {
  const drawer = $("aside");
  if (!drawer) return;
  open = open && narrow.matches;
  const trigger = $('header [data-act="menu"]');
  const wasOpen = app.classList.contains("opened");
  drawer.inert = narrow.matches && !open;
  trigger.setAttribute("aria-expanded", String(open));
  $(".workspace").inert = open;
  app.classList.toggle("opened", open);
  if (open) drawer.querySelector("a.active")?.focus();
  else if (wasOpen && narrow.matches) trigger.focus();
}
narrow.addEventListener("change", () => toggleDrawer(app.classList.contains("opened")));
function route() {
  if (!session?.user || !$("main")) return;
  const [k, id] = location.hash.slice(1).split("/");
  page = Object.hasOwn(pages, k) && visible(k) ? k : "home";
  projectId = data.projects.some((x) => x.id === +id) ? +id : 0;
  if (["plans", "pm", "report", "governance"].includes(page) && !projectId)
    projectId = data.projects[0]?.id || 0;
  toggleDrawer();
  popup.close();
  render();
  window.scrollTo(0, 0);
}
window.onhashchange = route;
const canEdit = (k, record) =>
  admin ||
  (k === "tasks" &&
    session.role === "MEMBER" &&
    session.personId &&
    session.personId === record?.personId);
const common = () => ({
  data,
  session,
  admin,
  api,
  avatar,
  esc,
  icon,
  modal,
  refresh,
  toast,
});
async function render() {
  const token = ++revision;
  document
    .querySelectorAll("nav a")
    .forEach((a) => a.classList.toggle("active", a.dataset.nav === page));
  const requiresProject = ["plans", "pm", "report", "governance"].includes(page);
  const [label, , item] = pages[page],
    filter =
      ["tasks", "people", "risks", "costs"].includes(page) || requiresProject;
  for (const link of document.querySelectorAll("nav a")) {
    if (link.dataset.nav === page) link.setAttribute("aria-current", "page");
    else link.removeAttribute("aria-current");
    const sameProject = [
      "plans",
      "pm",
      "report",
      "governance",
      "tasks",
      "risks",
      "costs",
      "people",
    ].includes(link.dataset.nav);
    link.href =
      "#" +
      link.dataset.nav +
      (projectId && sameProject ? "/" + projectId : "");
  }
  document.title = label + " · Quản lý Dự Án";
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
    canEdit: admin || session.role === "MEMBER",
    editable: (t) => !!canEdit("tasks", t),
    api,
    remember,
    admin,
    states,
    toast,
  };
  let governanceRows;
  try {
    if (page === "governance" && projectId) {
      $("main").setAttribute("aria-busy", "true");
      governanceRows = await api("/api/governance?paged=true&projectId=" + projectId);
    } else if (page === "accounts" || page === "people" || page === "tasks") {
      $("main").setAttribute("aria-busy", "true");
      if (page === "accounts") data.accounts = await api("/api/accounts");
      else await loadOperations(page, context);
    }
  } catch (err) {
    if (token === revision)
      $("main").innerHTML =
        '<section class="panel"><p role="alert">' +
        esc(err.message) +
        '</p><button class="primary" data-act="refresh">Thử lại</button></section>';
    return;
  } finally {
    if (token === revision) $("main").removeAttribute("aria-busy");
  }
  if (token !== revision) return;
  const body =
    requiresProject && !projectId
      ? '<section class="panel">Chưa có dự án trong phạm vi truy cập. <a href="#projects">Mở danh mục dự án</a></section>'
      : page === "governance"
        ? '<section id="gov" aria-label="Sổ quản trị AI"></section>'
      : page === "report"
        ? report(projectId, { ...context, today })
        : page === "plans"
          ? plans(projectId, {
              data,
              api,
              toast,
              esc,
              icon,
              edit,
              admin,
              money,
              date,
              remember,
            })
          : page === "pm"
            ? pm(projectId, { ...common(), date, today, taskMap })
            : page === "accounts"
              ? accountList(common())
              : page === "home"
                ? home()
                : page === "projects"
                  ? projects()
                  : page === "events"
                    ? historyList()
                    : operations(page, context);
  $("main").innerHTML =
    `<div class="heading"><h1>${page === "home" ? "Tổng quan dự án" : label}</h1>${filter ? `<select id="scope" aria-label="Lọc dự án">${requiresProject ? "" : '<option value="">Tất cả dự án</option>'}${options(data.projects, projectId)}</select>` : ""}<div class="grow"></div>${!fields[page] ? "" : btn("export", "download", "Xuất CSV")}${admin && page !== "events" && !requiresProject ? `<button class="primary" data-add="${item ? page : "projects"}">${icon("plus")} ${item ? "Thêm " + item : "Tạo dự án"}</button>` : ""}</div>${body}`;
  if (page === "governance" && projectId)
    governance($("#gov"), projectId, governanceRows, common());
  if (page === "tasks" && session.personId) {
    const picker = $('select[data-op-select="person"]');
    if (
      picker &&
      [...picker.options].some((o) => +o.value === session.personId)
    ) {
      const label = document.createElement("label");
      label.id = "mine-only";
      label.innerHTML = '<input type="checkbox">Việc của tôi';
      const checkbox = label.firstElementChild;
      checkbox.checked = +picker.value === session.personId;
      checkbox.onchange = () => {
        picker.value = checkbox.checked ? String(session.personId) : "";
        picker.dispatchEvent(new Event("change", { bubbles: true }));
      };
      $(".heading .grow").before(label);
    }
  }
  if (filter)
    $("#scope").onchange = (e) =>
      (location.hash = page + (e.target.value ? "/" + e.target.value : ""));
}
const pct = (a, b) => (b ? (BigInt(a) * 100n + BigInt(b) / 2n) / BigInt(b) : 0);
const sum = (rows, key) => rows.reduce((s, t) => s + BigInt(t[key]), 0n);
const scoped = (list, id) => list.filter((r) => !id || r.projectId === id);
const late = (t) => t.status !== "DONE" && t.end < today();
const shortMoney = (n) =>
  n >= 1e6
    ? new Intl.NumberFormat("vi-VN", {
        notation: "compact",
        maximumFractionDigits: 1,
      }).format(BigInt(n)) + " ₫"
    : money(n);
function home() {
  const { projects: ps, taskCounts: counts, risks } = data;
  const total = admin ? BigInt(data.totals.budget) : 0n,
    paid = admin ? BigInt(data.totals.spent) : 0n;
  const countTasks = (rows, status) =>
    rows.reduce(
      (acc, item) =>
        acc + (!status || item.status === status ? +item.count : 0),
      0,
    );
  const done = countTasks(counts, "DONE"),
    taskCount = countTasks(counts);
  const overdue = counts.reduce((n, x) => n + Number(x.late), 0);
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
      `${done}<small> / ${taskCount}</small>`,
      `${overdue} việc quá hạn`,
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
  if (!admin)
    metrics[2] = [
      "people",
      "users",
      "Nhân sự",
      data.people.length,
      "Thành viên trong phạm vi",
    ];
  let angle = 0;
  const slices = Object.entries(states.tasks).map(([k, v], i) => {
    const count = countTasks(counts, k),
      color = ["#dce3ef", "#bb841f", "#ffba5c", "#16b89a"][i],
      from = angle;
    angle += (360 * count) / (taskCount || 1);
    return { v, count, color, arc: `${color} ${from}deg ${angle}deg` };
  });
  return `<div class="metrics">${metrics.map(([url, n, l, v, s], i) => `<a class="panel tone${i}" href="#${url}"><span><i>${icon(n, 20)}</i>${l}</span><strong>${v}</strong><small>${s}</small></a>`).join("")}</div>
 <div class="dash"><section class="panel"><div class="line"><h2>Tiến độ từng dự án</h2><a href="#projects">Xem tất cả ${icon("arrow-up-right", 16)}</a></div>
 ${
   ps
     .slice(0, 6)
     .map((p, i) => {
       const group = scoped(counts, p.id),
         percent = pct(countTasks(group, "DONE"), countTasks(group));
       return `<a class="pRow tone${i % 5}" href="#tasks/${p.id}"><i>${esc(p.code.slice(0, 3))}</i><b>${esc(p.name)}</b><div><div style="width:${percent}%"></div></div><strong>${percent}%</strong></a>`;
     })
     .join("") || "Chưa có dự án."
 }</section>
 <section class="panel"><h2>Trạng thái công việc</h2><div class="ring" style="background:conic-gradient(${taskCount ? slices.map((x) => x.arc).join(",") : "#eee"})"><div><strong>${pct(done, taskCount)}%</strong>Hoàn tất</div></div><div class="legend">${slices.map((x) => `<span><i style="background:${x.color}"></i>${x.v}<b>${x.count}</b></span>`).join("")}</div></section></div>
 <section class="panel"><div class="line"><h2>Việc cần theo dõi</h2><a href="#tasks">Bảng công việc ${icon("arrow-up-right", 16)}</a></div>${taskRows(
   data.focusTasks.slice(0, 6),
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
  return `<div class="cards">${
    data.projects
      .map(
        (p, i) =>
          `<article class="panel tone${i % 5}"><div class="line"><i>${esc(p.code)}</i><small>${states.projects[p.status]}</small><button data-edit="projects:${p.id}" aria-label="Chi tiết dự án">${icon(admin ? "pencil" : "ellipsis")}</button></div><h2>${esc(p.name)}</h2><p>${esc(p.description)}</p><small>${date(p.start)} – ${date(p.end)}</small>${
            admin
              ? `<p>Đã chi ${shortMoney(
                  sum(
                    scoped(data.costs, p.id).filter(
                      (c) => c.status === "APPROVED",
                    ),
                    "amount",
                  ),
                )} / ${shortMoney(p.budget)}</p>`
              : ""
          }<div class="line">${[
            "tasks",
            "plans",
            "pm",
            "report",
            "costs",
            "risks",
          ]
            .filter(visible)
            .map(
              (k) =>
                `<a href="#${k}/${p.id}">${pages[k][0]} ${icon("chevron-right", 14)}</a>`,
            )
            .join("")}</div></article>`,
      )
      .join("") ||
    (admin ? "Tạo dự án đầu tiên để bắt đầu." : "Chưa được cấp quyền dự án.")
  }</div>`;
}
function historyList() {
  const label = {
    ...labels,
    id: "Mã",
    version: "Phiên bản",
    username: "Tài khoản",
    enabled: "Kích hoạt",
    projectIds: "Dự án",
    month: "Tháng",
    closedOn: "Khóa sổ đến",
    resolution: "Kết luận",
    taskId: "Công việc",
    taskIds: "Danh sách việc",
    type: "Loại hồ sơ",
    author: "Người ghi",
  };
  const format = (key, x) => {
    if (x == null) return "—";
    if (pmLabel(key, x)) return pmLabel(key, x);
    if (typeof x === "boolean") return x ? "Có" : "Không";
    if (["budget", "rate", "amount"].includes(key) && /^\d+$/.test(String(x)))
      return money(x);
    if (key === "status")
      for (const state of Object.values(states))
        if (Object.hasOwn(state, x)) return state[x];
    return esc(
      Array.isArray(x)
        ? x.join(", ")
        : typeof x === "object"
          ? JSON.stringify(x)
          : x,
    );
  };
  const details = (e) => {
    const before = e.before || {},
      after = e.after || {};
    const keys = [
      ...new Set([...Object.keys(before), ...Object.keys(after)]),
    ].filter(
      (k) =>
        !/(password|hash|token|secret)/i.test(k) &&
        JSON.stringify(before[k]) !== JSON.stringify(after[k]),
    );
    return keys.length
      ? `<details><summary>Chi tiết thay đổi</summary><div class="audit-grid"><b>Thuộc tính</b><b>Trước</b><b>Sau</b>${keys.map((k) => `<span>${esc(Object.hasOwn(label, k) ? label[k] : k)}</span><span>${format(k, before[k])}</span><span>${format(k, after[k])}</span>`).join("")}</div></details>`
      : "";
  };
  return `<section class="panel"><h2>100 thay đổi gần nhất</h2>${data.events.map((e) => `<div class="event"><b>${esc(e.actor)}</b><span>${esc(e.action)}</span><small>${new Date(e.date).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}</small>${details(e)}</div>`).join("")}</section>`;
}
function calendarDialog(lock) {
  const last = data.lockedThrough;
  const next = last
    ? new Date(Date.parse(last + "-01") + 32 * 86400000)
        .toISOString()
        .slice(0, 7)
    : "";
  modal(
    lock ? "Khóa kỳ chi phí" : "Thêm ngày nghỉ",
    `<form id="editor">${
      lock
        ? `<label class="wide">Khóa đến hết tháng<input required type="month" name="month" min="${esc(next)}" max="${today().slice(0, 7)}"></label>
     <small class="wide">Áp dụng cho mọi dự án. Các khoản chi, lịch nghỉ và kế hoạch đã chốt sẽ không thể chỉnh sửa. Hãy kiểm tra các khoản chờ duyệt trước khi khóa.</small>`
        : `<label>Ngày nghỉ<input required type="date" name="date" value="${today()}" ${next ? 'min="' + next + '-01"' : ""}></label>
      <label>Áp dụng<select name="personId"><option value="">Toàn nhóm</option>${options(data.people)}</select></label>
      <label class="wide">Nội dung<input required name="title" maxlength="100" placeholder="Ví dụ: Nghỉ phép năm"></label>`
    }
      <div class="wide danger" role="alert"></div><div class="wide line"><span class="grow"></span><button type="button" data-act="close">Hủy</button><button class="primary">${lock ? "Khóa kỳ" : "Lưu"}</button></div></form>`,
  );
  const f = $("#editor");
  f.onsubmit = async (e) => {
    e.preventDefault();
    const payload = Object.fromEntries(new FormData(f));
    if (!lock) payload.personId = +payload.personId || null;
    if (
      lock &&
      !confirm(
        "Khóa toàn bộ kỳ đến hết " +
          payload.month +
          "? Thao tác không thể hoàn tác.",
      )
    )
      return;
    const button = f.querySelector(".primary");
    button.disabled = true;
    try {
      await api("/api/" + (lock ? "lock" : "holidays"), "POST", payload);
      await refresh();
    } catch (err) {
      f.querySelector("[role=alert]").textContent = err.message;
    } finally {
      button.disabled = false;
    }
  };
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
  costs: "title projectId category date amount status",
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
  popup.setAttribute("aria-label", title);
  if (!popup.open) popup.showModal();
  else
    popup
      .querySelector(
        "input:not(:disabled),select:not(:disabled),textarea:not(:disabled),button",
      )
      ?.focus();
  popup.scrollTop = 0;
}
function edit(k, id = 0, defaults = {}) {
  if (!visible(k)) return;
  if (k === "accounts") return accountEditor(common());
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
    ? k === "tasks"
      ? taskMap.get(+id)
      : data[k].find((r) => r.id === +id)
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
  if (!record) return toast("Dữ liệu đã thay đổi. Hãy tải lại.");
  const fixedTask =
    k === "tasks" && id && record.start.slice(0, 7) <= data.lockedThrough;
  const fixedCost = k === "costs" && id && record.status !== "PENDING";
  const locked =
    k === "costs" && id && record.date.slice(0, 7) <= data.lockedThrough;
  const writable = canEdit(k, record) && !locked;
  const input = (key) => {
    const value = record[key] ?? "",
      attr = `name="${key}" ${writable && (!fixedCost || key === "status") && (!fixedTask || !["projectId", "personId", "hours", "start", "end"].includes(key)) && (admin || ["spent", "status"].includes(key)) ? "" : "disabled"}`,
      v = esc(value);
    const map =
      key === "status" ? states[k] : key === "priority" ? priority : null;
    const rows = map
      ? Object.entries(map)
          .filter(
            ([id]) => !fixedCost || id === "PENDING" || id === record.status,
          )
          .map(([id, name]) => ({ id, name }))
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
    `<form id="editor">${visibleFields(k)
      .filter((key) => key !== "status" || k !== "costs" || id)
      .map(input)
      .join(
        "",
      )}${k === "tasks" && id ? `<div class="wide pm-shortcuts"><a href="#pm/${record.projectId}/COMMENT/${id}">Bình luận</a><a href="#pm/${record.projectId}/TIME/${id}">Phiếu ghi giờ</a><a href="#pm/${record.projectId}/ISSUE/${id}">Vướng mắc</a></div>` : ""}${fixedTask ? '<small class="wide">Kế hoạch đã khóa.</small>' : ""}${!locked && fixedCost ? '<small class="wide">Để sửa nội dung, chuyển khoản chi về Chờ duyệt và lưu trước.</small>' : ""}${locked ? '<small class="wide">Kỳ chi phí này đã khóa.</small>' : ""}<div class="wide danger" role="alert"></div>${writable ? `<div class="line wide">${admin && id && !fixedTask && !(fixedCost && record.status === "APPROVED") ? '<button type="button" class="danger" id="remove">Xóa</button>' : ""}<span class="grow"></span><button data-act="close" type="button">Hủy</button><button class="primary">Lưu</button></div>` : ""}</form>`,
  );
  const f = $("#editor");
  if (!writable) return;
  if (k === "tasks" && !fixedTask) {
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
    if (!admin || fixedTask || fixedCost) return save(k, { ...record, ...obj });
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
    await loadData();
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
function search(overdue = false) {
  modal(
    overdue ? "Việc quá hạn" : "Tìm trong không gian làm việc",
    (overdue
      ? ""
      : '<input id="query" maxlength="200" placeholder="Nhập tên, mã hoặc từ khóa…" aria-label="Từ khóa">') +
      '<div id="matches"></div>',
  );
  const normalize = (t) =>
    t
      .toLowerCase()
      .normalize("NFD")
      .replace(/\p{M}/gu, "")
      .replaceAll("đ", "d");
  const q = $("#query"),
    box = $("#matches");
  let timeout,
    index = 0;
  async function show(term, request, after = 0) {
    if (!box.isConnected) return;
    try {
      const params = new URLSearchParams({ limit: 40, after, q: term });
      if (overdue) params.set("overdue", "true");
      const result = await api("/api/tasks-page?" + params);
      if (request !== index || !box.isConnected) return;
      remember(result.items);
      box.querySelector("[data-more]")?.remove();
      box.querySelector("[data-searching]")?.remove();
      if (result.items.length)
        box.insertAdjacentHTML("beforeend", taskRows(result.items));
      if (result.next != null) {
        box.insertAdjacentHTML(
          "beforeend",
          '<button class="match" data-more>Xem thêm công việc</button>',
        );
        box.querySelector("[data-more]").onclick = (e) => {
          e.currentTarget.disabled = true;
          show(term, request, result.next);
        };
      }
      if (!box.children.length) box.textContent = "Không có kết quả phù hợp.";
    } catch (err) {
      if (request === index) box.textContent = err.message;
    }
  }
  function update() {
    clearTimeout(timeout);
    const request = ++index,
      term = q?.value.trim() || "";
    box.innerHTML =
      (overdue
        ? ""
        : Object.keys(fields)
            .filter((k) => k !== "tasks" && visible(k))
            .flatMap((k) =>
              data[k]
                .filter((r) =>
                  normalize(Object.values(r).join(" ")).includes(
                    normalize(term),
                  ),
                )
                .map(
                  (r) =>
                    `<button class="match" data-edit="${k}:${r.id}">${esc(r.name || r.title)} <small>${pages[k][0]}</small></button>`,
                ),
            )
            .join("")) + "<small data-searching>Đang tìm công việc…</small>";
    timeout = setTimeout(() => show(term, request), term ? 200 : 0);
  }
  if (q) {
    q.focus();
    q.oninput = update;
  }
  update();
}
async function exportCsv() {
  const target = page,
    scope = projectId;
  const keys = visibleFields(target);
  let rows = ["risks", "costs"].includes(target)
    ? scoped(data[target], scope)
    : data[target];
  if (target === "tasks") {
    rows = [];
    let after = 0;
    do {
      const result = await api(
        "/api/tasks-page?" +
          new URLSearchParams({
            after,
            limit: 200,
            ...(scope ? { projectId: scope } : {}),
          }),
      );
      rows.push(...result.items);
      after = result.next;
    } while (after != null);
  }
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
              ? states[target][r[k]]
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
  a.download = `Quản lý Dự Án-${target}-${today()}.csv`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}
document.addEventListener("click", async (e) => {
  const b = e.target.closest("[data-act],[data-edit],[data-add],nav a");
  if (!b) return;
  const d = b.dataset;
  if (d.nav) toggleDrawer();
  if (d.edit) {
    const [k, id] = d.edit.split(":");
    return edit(k, +id);
  }
  if (d.add) return edit(d.add);
  try {
    switch (d.act) {
      case "holiday":
      case "lock":
        return calendarDialog(d.act === "lock");
      case "cancel-holiday":
        if (confirm("Xóa ngày nghỉ này?")) {
          await api("/api/holidays/" + d.id, "DELETE");
          await refresh();
        }
        return;
      case "password":
        toggleDrawer();
        return changePassword(common());
      case "account":
        return accountEditor(
          common(),
          data.accounts.find((a) => a.username === d.user),
        );
      case "revoke":
        return await revoke(
          common(),
          data.accounts.find((a) => a.username === d.user),
        );
      case "logout":
        await api("/logout", "POST");
        location.replace("/");
        break;
      case "menu":
        toggleDrawer(!app.classList.contains("opened"));
        break;
      case "close":
        popup.close();
        break;
      case "search":
        search();
        break;
      case "export":
        await exportCsv();
        break;
      case "refresh": {
        const trigger = $('header [data-act="refresh"]');
        if (trigger.hasAttribute("aria-busy")) return;
        trigger.setAttribute("aria-disabled", "true");
        trigger.setAttribute("aria-busy", "true");
        try {
          await refresh();
        } finally {
          trigger.removeAttribute("aria-busy");
          trigger.removeAttribute("aria-disabled");
        }
        break;
      }
      case "bell":
        search(true);
        break;
      case "help":
        toggleDrawer();
        modal(
          "Bắt đầu với Quản lý Dự Án",
          !admin
            ? `<p>Bạn chỉ xem được các dự án đã cấp quyền. Chọn Công việc để lọc theo người phụ trách, hạn hoàn thành và mức ưu tiên.</p>${session.role === "MEMBER" ? "<p>Chọn công việc được giao để cập nhật số giờ đã làm hoặc đổi trạng thái. Trên máy tính, kéo thẻ sang cột mới để đổi trạng thái.</p>" : ""}<p>Mở Kế hoạch để xem lịch dự án. Vào Hồ sơ dự án để theo dõi mốc, thay đổi và các lần bàn giao.</p><p>Nhấn Ctrl K hoặc ⌘ K để tìm nhanh. Nhấn Esc để đóng cửa sổ.</p>`
            : `<p>1. Tạo dự án, đặt ngân sách và thời hạn. Thêm nhân sự, sau đó mở Tài khoản để liên kết từng người, phân vai trò và cấp quyền dự án.</p><p>2. Mở Công việc, chọn dự án và thêm việc. Kéo thẻ sang cột mới hoặc mở thẻ để sửa trạng thái và số giờ đã làm.</p><p>3. Kiểm tra tải theo tuần, ghi nhận khoản chi và đánh giá rủi ro. Mở Nhật ký để xem ai vừa cập nhật.</p><p>Mở Kế hoạch để xem lịch dự án. Vào Hồ sơ dự án để theo dõi mốc, thay đổi và các lần bàn giao.</p><p>Nhấn Ctrl K hoặc ⌘ K để tìm nhanh. Nhấn Esc để đóng cửa sổ. Nút tải lại lấy thay đổi từ các thành viên khác.</p><p>CSV bao gồm toàn bộ dữ liệu của phân hệ trong phạm vi dự án, nhân sự xuất toàn nhóm.</p>`,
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
  if (e.key === "Escape" && !popup.open) toggleDrawer();
});
boot().catch((e) => (app.textContent = e.message));
