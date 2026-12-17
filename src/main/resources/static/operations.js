// Views share the current immutable snapshot. Only filters live outside the server.
const lanes = {
  TODO: "Cần làm",
  DOING: "Đang làm",
  REVIEW: "Chờ duyệt",
  DONE: "Hoàn tất",
};
const priorities = { HIGH: "Cao", MEDIUM: "Vừa", LOW: "Thấp" };
const riskStates = {
  OPEN: "Đang mở",
  MITIGATING: "Đang xử lý",
  CLOSED: "Đã đóng",
};
const day = 86400000;
const localDate = new Intl.DateTimeFormat("sv-SE", {
  timeZone: "Asia/Ho_Chi_Minh",
});
const today = () => Date.parse(localDate.format(new Date()));
const iso = (n) => new Date(n).toISOString().slice(0, 10);
const short = (n) => iso(n).slice(5).split("-").reverse().join("/");
const monday = () => today() - ((new Date(today()).getUTCDay() + 6) % 7) * day;
const decimal = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const hours = (n) => decimal.format(n) + " giờ";
const sum = (items, f) => items.reduce((n, item) => n + f(item), 0);
const scoped = (rows) =>
  rows.filter((row) => !ctx.projectId || row.projectId === ctx.projectId);
const filters = {
  mode: "board",
  person: "",
  priority: "",
  due: "",
  week: 0,
  time: 0,
  cell: "",
  risk: "",
  category: "",
};
let ctx, projects, people, esc, icon, avatar, money, date, section;
const code = (row) =>
  '<span class="op-code">' +
  esc(projects.get(row.projectId)?.code || "—") +
  "</span>";
const progress = (value, max, tone = "") =>
  `<div class="op-track ${tone}"><i style="width:${Math.min(100, max ? (value * 100) / max : value ? 100 : 0)}%"></i></div>`;
const summary = (entries) =>
  `<div class="op-summary">${entries.map(([label, value, color]) => `<div><small>${label}</small><strong class="${color || ""}">${value}</strong></div>`).join("")}</div>`;
const blank = (text) => `<div class="op-blank">${text}</div>`;
function select(key, title, options) {
  return `<select aria-label="${title}" data-op-select="${key}"><option value="">${title}</option>${Object.entries(
    options,
  )
    .map(
      ([k, v]) =>
        `<option value="${esc(k)}" ${filters[key] === k ? "selected" : ""}>${esc(v)}</option>`,
    )
    .join("")}</select>`;
}
function table(title, headers, rows) {
  return `<section class="op-panel"><div class="op-title">${title}</div>${rows.length ? `<div class="op-scroll"><table><thead><tr>${headers.map((h) => "<th>" + h + "</th>").join("")}</tr></thead><tbody>${rows.join("")}</tbody></table></div>` : blank("Chưa có dữ liệu trong phạm vi đã chọn.")}</section>`;
}
function person(row) {
  const user = people.get(row.personId);
  return user
    ? `<span class="op-flex">${avatar(user)} ${esc(user.name)}</span>`
    : "—";
}
const action = (id, label) =>
  `<button class="op-link" data-op-id="${id}">${esc(label)}</button>`;
const overdue = (task) =>
  task.status !== "DONE" && Date.parse(task.end) < today();
const priority = (t) =>
  `<span class="op-chip op-${t.priority}">${priorities[t.priority]}</span>`;
function taskCard(t) {
  return `<button type="button" draggable="${ctx.canEdit !== false}" data-op-id="${t.id}" class="op-task">
    <span class="op-between">${code(t)}${priority(t)}</span>
    <strong>${esc(t.title)}</strong>
    <span class="op-between"><small class="op-flex ${overdue(t) ? "op-red" : ""}">${icon("calendar-days", 15)} ${short(Date.parse(t.end))} · ${hours(t.hours)}</small>
    <span title="${esc(people.get(t.personId)?.name || "")}">${avatar(people.get(t.personId))}</span></span>
  </button>`;
}
function board(tasks) {
  return `<div class="op-board">${Object.entries(lanes)
    .map(([key, value]) => {
      const group = tasks.filter((t) => t.status === key);
      return `<section data-op-lane="${key}" class="op-lane op-${key}">
      <div class="op-between"><b><i></i>${value} <small>${group.length}</small></b>${ctx.canEdit === false || ctx.canCreate === false ? "" : `<button data-op-add="${key}" aria-label="Thêm việc vào cột ${value}">${icon("plus")}</button>`}</div>
      ${group.map(taskCard).join("") || blank("Chưa có việc")}</section>`;
    })
    .join("")}</div>`;
}
function navigation(key, step, label) {
  return `<div class="op-period"><button aria-label="Lùi ${step}" data-op-shift="${key}" data-delta="-1">${icon("chevron-left")}</button>
    <button data-op-shift="${key}" data-delta="0" title="Về hiện tại">${label}</button><button aria-label="Tiến ${step}" data-op-shift="${key}" data-delta="1">${icon("chevron-right")}</button></div>`;
}
function timeline(tasks) {
  const from = monday() + filters.time * 14 * day;
  const to = from + 14 * day;
  const rows = tasks
    .filter((t) => Date.parse(t.start) < to && Date.parse(t.end) >= from)
    .sort((a, b) => a.start.localeCompare(b.start));
  return `<section class="op-panel"><div class="op-title op-between">Lịch hai tuần ${navigation("time", "hai tuần", short(from) + " – " + short(to - day) + "/" + iso(to - day).slice(0, 4))}</div>
    <div class="op-scroll"><div class="op-timeline"><b>Công việc</b>${Array.from({ length: 14 }, (_, i) => `<small class="${from + i * day === today() ? "op-now" : ""}">${short(from + i * day)}</small>`).join("")}
    ${rows
      .map((t) => {
        const left = Math.max(0, (Date.parse(t.start) - from) / day);
        const right = Math.min(14, (Date.parse(t.end) - from) / day + 1);
        return `<div>${code(t)} ${action(t.id, t.title)}</div><div class="op-days">
         <button class="op-${t.status}" aria-label="${esc(t.title)}" title="${esc(t.title)} · ${date(t.start)} – ${date(t.end)}" data-op-id="${t.id}" style="grid-column:${left + 1}/${right + 1}">${lanes[t.status]}</button></div>`;
      })
      .join(
        "",
      )}</div></div>${rows.length ? "" : blank("Không có công việc trong hai tuần này.")}</section>`;
}
function tasks() {
  if (!people.has(+filters.person)) filters.person = "";
  const rows = scoped(ctx.data.tasks).filter(
    (t) =>
      (!filters.person || t.personId === +filters.person) &&
      (!filters.priority || t.priority === filters.priority) &&
      (!filters.due ||
        (filters.due === "late"
          ? overdue(t)
          : t.status !== "DONE" &&
            Date.parse(t.end) >= today() &&
            Date.parse(t.end) < today() + 7 * day)),
  );
  return `<div class="op-tools">
    <div class="op-segment">${[
      ["board", "columns-3", "Bảng"],
      ["list", "list", "Danh sách"],
      ["time", "chart-gantt", "Tiến độ"],
    ]
      .map(
        ([key, symbol, label]) =>
          `<button aria-pressed="${filters.mode === key}" data-op-mode="${key}">${icon(symbol, 16)}${label}</button>`,
      )
      .join("")}</div>
    ${select("person", "Người phụ trách", Object.fromEntries(ctx.data.people.map((p) => [p.id, p.name])))}
    ${select("priority", "Ưu tiên", priorities)}
    ${select("due", "Hạn hoàn thành", { late: "Quá hạn", soon: "Trong 7 ngày" })}</div>
    ${
      filters.mode === "board"
        ? board(rows)
        : filters.mode === "time"
          ? timeline(rows)
          : table(
              "Danh sách công việc · " + rows.length,
              [
                "Tên công việc",
                "Dự án",
                "Phụ trách",
                "Ưu tiên",
                "Trạng thái",
                "Hạn",
                "Đã làm / Dự kiến",
              ],
              rows.map(
                (t) => `<tr>
      <td>${action(t.id, t.title)}</td><td>${code(t)}</td><td>${person(t)}</td><td>${priority(t)}</td><td><span class="op-chip op-${t.status}">${lanes[t.status]}</span></td>
      <td class="${overdue(t) ? "op-red" : ""}">${date(t.end)}</td><td>${decimal.format(t.spent)} / ${hours(t.hours)}</td></tr>`,
              ),
            )
    }`;
}
// Count working days inclusively, with bounded work even on multi-year tasks.
function weekdays(a, b) {
  if (a > b) return 0;
  const span = (b - a) / day + 1;
  let count = Math.floor(span / 7) * 5;
  for (let i = 0; i < span % 7; i++)
    if ((new Date(a + i * day).getUTCDay() + 6) % 7 < 5) count++;
  return count;
}
function weekly(t, start, end) {
  const a = Date.parse(t.start),
    b = Date.parse(t.end);
  if (b < start || a > end) return 0;
  const days = weekdays(a, b);
  return days
    ? (t.hours * weekdays(Math.max(start, a), Math.min(end, b))) / days
    : t.hours;
}
function resources() {
  const start = monday() + filters.week * 7 * day,
    end = start + 6 * day;
  const loads = new Map(
    ctx.data.people.map((p) => [
      p.id,
      { ...p, allocated: 0, total: 0, count: 0 },
    ]),
  );
  for (const t of ctx.data.tasks) {
    const p = loads.get(t.personId);
    if (!p) continue;
    const h = weekly(t, start, end);
    p.total += h;
    if (h && (!ctx.projectId || t.projectId === ctx.projectId)) {
      p.allocated += h;
      p.count++;
    }
  }
  const rows = [...loads.values()].sort((a, b) => b.allocated - a.allocated);
  return (
    summary([
      ["Giờ phân bổ", hours(sum(rows, (p) => p.allocated))],
      ["Sức làm việc toàn nhóm", hours(sum(rows, (p) => p.capacity))],
      [
        "Quá tải toàn nhóm",
        rows.filter((p) => p.total > p.capacity).length + " người",
        "op-red",
      ],
      [
        "Chi phí nhân sự dự kiến",
        money(Math.round(sum(rows, (p) => p.rate * p.allocated))),
      ],
    ]) +
    table(
      `<div class="op-between">Kế hoạch tuần ${navigation("week", "một tuần", short(start) + " – " + short(end) + "/" + iso(end).slice(0, 4))}</div>`,
      [
        "Thành viên",
        "Công việc",
        "Giờ phân bổ",
        "Mọi dự án / Tuần",
        "Đơn giá giờ",
        "Dự kiến",
      ],
      rows.map(
        (p) => `<tr>
      <td><div class="op-flex">${avatar(p)}<div>${action(p.id, p.name)}<small>${esc(p.role)}</small></div></div></td>
      <td>${p.count}</td><td>${hours(p.allocated)}</td><td class="${p.total > p.capacity ? "op-red" : ""}">${hours(p.total)} / ${hours(p.capacity)} ${progress(p.total, p.capacity, p.total > p.capacity ? "op-HIGH" : "op-DONE")}</td>
      <td>${money(p.rate)}</td><td>${money(Math.round(p.rate * p.allocated))}</td></tr>`,
      ),
    ) +
    "<p>Giờ kế hoạch chia đều từ thứ Hai đến thứ Sáu, kể cả việc đã hoàn tất. Việc chỉ diễn ra cuối tuần được tính trọn vào tuần đó. Mức quá tải tính trên mọi dự án.</p>"
  );
}
const score = (r) => r.probability * r.impact;
const severity = (n) => (n >= 15 ? "op-HIGH" : n >= 6 ? "op-MEDIUM" : "op-LOW");
function risks() {
  const all = scoped(ctx.data.risks)
    .filter((r) => !filters.risk || filters.risk === r.status)
    .sort((a, b) => score(b) - score(a));
  const rows = all.filter(
    (r) => !filters.cell || filters.cell === r.probability + "-" + r.impact,
  );
  const cells = all.reduce((counts, r) => {
    const key = r.probability + "-" + r.impact;
    counts[key] = (counts[key] || 0) + 1;
    return counts;
  }, {});
  return (
    `<div class="op-risk-top op-panel"><div><h3>Ma trận rủi ro</h3><p>Chọn một ô để lọc theo xác suất và tác động. Chọn lại để bỏ lọc.</p>
    <div class="op-tools">${select("risk", "Mọi trạng thái", riskStates)}${filters.cell ? `<button class="op-link" data-op-cell="">Bỏ lọc ô</button>` : ""}</div>
    <div class="op-tools"><span class="op-chip op-LOW">Thấp · 1–5</span><span class="op-chip op-MEDIUM">Vừa · 6–14</span><span class="op-chip op-HIGH">Cao · 15–25</span></div></div>
    <div class="op-matrix"><small>Xác suất ↑</small>${[5, 4, 3, 2, 1]
      .map(
        (p) =>
          `<span>${p}</span>` +
          [1, 2, 3, 4, 5]
            .map((i) => {
              const key = p + "-" + i;
              return `<button data-op-cell="${key}" aria-label="Xác suất ${p}, tác động ${i}, ${cells[key] || 0} rủi ro" aria-pressed="${filters.cell === key}" class="${severity(p * i)}">${cells[key] || "·"}</button>`;
            })
            .join(""),
      )
      .join(
        "",
      )}<span></span>${[1, 2, 3, 4, 5].map((i) => "<span>" + i + "</span>").join("")}<small>Tác động →</small></div></div>` +
    table(
      "Sổ rủi ro · " + rows.length,
      [
        "Rủi ro",
        "Dự án",
        "Phụ trách",
        "Điểm",
        "Phương án ứng phó",
        "Trạng thái",
      ],
      rows.map(
        (
          r,
        ) => `<tr><td>${action(r.id, r.title)}</td><td>${code(r)}</td><td>${person(r)}</td>
      <td><span class="op-chip ${severity(score(r))}">${r.probability} × ${r.impact} = ${score(r)}</span></td>
      <td class="op-wrap">${esc(r.response || "—")}</td><td>${riskStates[r.status]}</td></tr>`,
      ),
    )
  );
}
function costs() {
  const all = scoped(ctx.data.costs).sort((a, b) =>
    b.date.localeCompare(a.date),
  );
  const spendingCategories = [...new Set(all.map((c) => c.category))];
  if (!spendingCategories.includes(filters.category)) filters.category = "";
  const rows = all.filter(
    (c) => !filters.category || c.category === filters.category,
  );
  const items = ctx.data.projects.filter(
    (p) => !ctx.projectId || p.id === ctx.projectId,
  );
  const budget = sum(items, (p) => p.budget),
    spent = sum(all, (c) => c.amount);
  const totals = new Map();
  all.forEach((c) =>
    totals.set(c.projectId, (totals.get(c.projectId) || 0) + c.amount),
  );
  return (
    summary([
      ["Ngân sách", money(budget)],
      ["Đã ghi nhận", money(spent)],
      [
        "Còn lại",
        money(budget - spent),
        spent > budget ? "op-red" : "op-green",
      ],
    ]) +
    `<div class="op-panel op-budgets">${
      items
        .map((p) => {
          const cost = totals.get(p.id) || 0;
          return `<div><b>${esc(p.name)}</b>${progress(cost, p.budget, cost > p.budget ? "op-HIGH" : "op-DOING")}
    <div class="op-between"><small>${money(cost)} / ${money(p.budget)}</small><b class="${cost > p.budget ? "op-red" : ""}">${p.budget ? Math.round((cost * 100) / p.budget) + "%" : cost ? "Vượt ngân sách" : "—"}</b></div></div>`;
        })
        .join("") || blank("Chưa có dự án.")
    }</div>` +
    table(
      `<div class="op-between">Khoản chi · ${money(sum(rows, (c) => c.amount))} ${select("category", "Mọi danh mục", Object.fromEntries(spendingCategories.map((c) => [c, c])))}</div>`,
      ["Nội dung", "Dự án", "Danh mục", "Ngày chi", "Số tiền"],
      rows.map(
        (c) =>
          `<tr><td>${action(c.id, c.title)}</td><td>${code(c)}</td><td>${esc(c.category)}</td><td>${date(c.date)}</td><td><b>${money(c.amount)}</b></td></tr>`,
      ),
    ) +
    "<p>Ngân sách chỉ trừ các khoản chi đã ghi nhận. Chi phí nhân sự dự kiến được theo dõi riêng ở trang nhân sự.</p>"
  );
}
export function operations(page, context) {
  ctx = context;
  section = page;
  ({ esc, icon, money, avatar, date } = ctx);
  projects = new Map(ctx.data.projects.map((p) => [p.id, p]));
  people = new Map(ctx.data.people.map((p) => [p.id, p]));
  return (
    '<div class="op-view">' +
    { tasks, people: resources, risks, costs }[page]() +
    "</div>"
  );
}
document.addEventListener("click", (event) => {
  const button = event.target.closest(".op-view button");
  if (!button) return;
  const { opId, opAdd, opMode, opShift, delta, opCell } = button.dataset;
  if (opId) return ctx.edit(section, +opId);
  if (opAdd && ctx.canCreate !== false)
    return ctx.edit("tasks", 0, {
      status: opAdd,
      ...(ctx.projectId ? { projectId: ctx.projectId } : {}),
      ...(filters.person ? { personId: +filters.person } : {}),
      ...(filters.priority ? { priority: filters.priority } : {}),
    });
  if (opMode) filters.mode = opMode;
  if (opShift) filters[opShift] = +delta ? filters[opShift] + +delta : 0;
  if (opCell !== undefined)
    filters.cell = filters.cell === opCell ? "" : opCell;
  ctx.rerender();
});
document.addEventListener("change", (event) => {
  const select = event.target.closest(".op-view select[data-op-select]");
  if (!select) return;
  filters[select.dataset.opSelect] = select.value;
  ctx.rerender();
});
let dragged;
function cleanup() {
  dragged = null;
  document
    .querySelectorAll(".op-target,.op-dragging")
    .forEach((el) => el.classList.remove("op-target", "op-dragging"));
}
document.addEventListener("dragstart", (event) => {
  const card = event.target.closest(".op-task");
  if (!card || ctx.canEdit === false) return;
  dragged = ctx.data.tasks.find((t) => t.id === +card.dataset.opId);
  event.dataTransfer.effectAllowed = "move";
  event.dataTransfer.setData("text/plain", String(dragged.id));
  card.classList.add("op-dragging");
});
document.addEventListener("dragover", (event) => {
  if (!dragged) return;
  const lane = event.target.closest(".op-lane");
  if (!lane) return;
  event.preventDefault();
  document.querySelector(".op-target")?.classList.remove("op-target");
  lane.classList.add("op-target");
});
document.addEventListener("dragend", cleanup);
document.addEventListener("drop", async (event) => {
  const lane = event.target.closest(".op-lane");
  if (!dragged || !lane) return;
  event.preventDefault();
  const task = dragged,
    status = lane.dataset.opLane;
  cleanup();
  if (task.status !== status) await ctx.save("tasks", { ...task, status });
});
