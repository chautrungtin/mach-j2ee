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
  decision: "",
  status: "",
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
  return `<button type="button" draggable="${ctx.editable(t)}" data-op-id="${t.id}" class="op-task">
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
// Each cursor belongs to one filter combination. Switching date windows restarts paging.
let cursors = [0],
  queryKey = "";
export async function loadOperations(page, context) {
  const params = new URLSearchParams();
  if (context.projectId) params.set("projectId", context.projectId);
  if (page === "people") {
    params.set("start", iso(monday() + filters.week * 7 * day));
    context.loads = await context.api("/api/workload?" + params);
    return;
  }
  if (!context.data.people.some((p) => p.id === +filters.person))
    filters.person = "";
  if (filters.person) params.set("personId", filters.person);
  if (filters.priority) params.set("priority", filters.priority);
  if (filters.status) params.set("status", filters.status);
  if (filters.due)
    params.set(filters.due === "late" ? "overdue" : "dueWithinWeek", "true");
  if (filters.mode === "time") {
    const start = monday() + filters.time * 14 * day;
    params.set("from", iso(start));
    params.set("to", iso(start + 13 * day));
  }
  const key = params.toString();
  if (key !== queryKey) {
    queryKey = key;
    cursors = [0];
  }
  params.set("after", cursors.at(-1));
  params.set("limit", 50);
  const result = await context.api("/api/tasks-page?" + params);
  context.items = result.items;
  context.next = result.next;
  context.remember(result.items);
}
function tasks() {
  const rows = ctx.items;
  const pager = `<div class="op-between op-pager"><small>Trang ${cursors.length} · ${rows.length} công việc trên trang</small><div class="op-period">
   <button data-op-page="prev" ${cursors.length === 1 ? "disabled" : ""}>${icon("chevron-left", 16)} Trước</button>
   <button data-op-page="next" ${ctx.next == null ? "disabled" : ""}>Tiếp ${icon("chevron-right", 16)}</button></div></div>`;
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
    ${select("status", "Trạng thái", lanes)}
    ${select("due", "Hạn hoàn thành", { late: "Quá hạn", soon: "Trong 7 ngày" })}</div>
    ${ctx.next != null || cursors.length > 1 ? pager : ""}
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
const totalMoney = (rows, key) => rows.reduce((n, r) => n + BigInt(r[key]), 0n);
function resources() {
  const start = monday() + filters.week * 7 * day,
    end = start + 6 * day;
  const rows = ctx.loads
    .map((w) => ({ ...people.get(w.personId), ...w, id: w.personId }))
    .sort((a, b) => b.allocated - a.allocated);
  const holidays = ctx.data.holidays
    .slice()
    .sort((a, b) => a.date.localeCompare(b.date));
  return (
    summary([
      ["Giờ phân bổ", hours(sum(rows, (p) => +p.allocated))],
      ["Giờ khả dụng", hours(sum(rows, (p) => +p.capacity))],
      [
        "Quá tải",
        rows.filter((p) => +p.total > +p.capacity).length + " người",
        "op-red",
      ],
      ...(ctx.admin
        ? [["Chi phí nhân sự dự kiến", money(totalMoney(rows, "estimate"))]]
        : []),
    ]) +
    table(
      `<div class="op-between">Kế hoạch tuần ${navigation("week", "một tuần", short(start) + " – " + short(end) + "/" + iso(end).slice(0, 4))}</div>`,
      [
        "Thành viên",
        "Công việc",
        "Giờ phân bổ",
        "Tổng / Khả dụng",
        ...(ctx.admin ? ["Đơn giá đầu tuần", "Dự kiến"] : []),
      ],
      rows.map(
        (p) => `<tr>
      <td><div class="op-flex">${avatar(p)}<div>${action(p.id, p.name)}<small>${esc(p.role)}</small></div></div></td>
      <td>${p.count}</td><td>${hours(p.allocated)}</td><td class="${+p.total > +p.capacity ? "op-red" : ""}">${hours(p.total)} / ${hours(p.capacity)} ${progress(+p.total, +p.capacity, +p.total > +p.capacity ? "op-HIGH" : "op-DONE")}</td>
      ${ctx.admin ? `<td>${money(p.rate)}</td><td>${money(p.estimate)}</td>` : ""}</tr>`,
      ),
    ) +
    "<p>Giờ phân bổ theo dự án đã chọn. Tổng giờ và mức quá tải tính trên mọi dự án trong phạm vi truy cập. " +
    (ctx.admin
      ? "Đơn giá hiển thị tại đầu tuần. Chi phí dự kiến áp dụng đơn giá theo từng kỳ."
      : "") +
    "</p>" +
    table(
      `<div class="op-between">Lịch nghỉ ${ctx.admin ? '<button class="op-link" data-act="holiday">+ Thêm ngày nghỉ</button>' : ""}</div>`,
      ["Ngày nghỉ", "Áp dụng", "Nội dung", ""],
      holidays.map(
        (
          h,
        ) => `<tr><td>${date(h.date)}</td><td>${h.personId ? person(h) : "Toàn nhóm"}</td><td class="op-wrap">${esc(h.title)}</td>
       <td>${ctx.admin ? (h.date.slice(0, 7) <= ctx.data.lockedThrough ? "Đã khóa" : `<button class="op-red" data-act="cancel-holiday" data-id="${h.id}">Xóa</button>`) : ""}</td></tr>`,
      ),
    )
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
    (c) =>
      (!filters.category || c.category === filters.category) &&
      (!filters.decision || c.status === filters.decision),
  );
  const items = ctx.data.projects.filter(
    (p) => !ctx.projectId || p.id === ctx.projectId,
  );
  const approved = all.filter((c) => c.status === "APPROVED"),
    budget = totalMoney(items, "budget"),
    spent = totalMoney(approved, "amount");
  const totals = new Map();
  approved.forEach((c) =>
    totals.set(c.projectId, (totals.get(c.projectId) || 0n) + BigInt(c.amount)),
  );
  return (
    summary([
      ["Ngân sách", money(budget)],
      ["Đã duyệt", money(spent)],
      [
        "Chờ duyệt",
        money(
          totalMoney(
            all.filter((c) => c.status === "PENDING"),
            "amount",
          ),
        ),
      ],
      [
        "Còn lại",
        money(budget - spent),
        spent > budget ? "op-red" : "op-green",
      ],
    ]) +
    `<div class="op-panel op-budgets">${
      items
        .map((p) => {
          const cost = totals.get(p.id) || 0n;
          return `<div><b>${esc(p.name)}</b>${progress(Number(cost), Number(p.budget), cost > p.budget ? "op-HIGH" : "op-DOING")}
    <div class="op-between"><small>${money(cost)} / ${money(p.budget)}</small><b class="${cost > p.budget ? "op-red" : ""}">${p.budget ? (cost * 100n + BigInt(p.budget) / 2n) / BigInt(p.budget) + "%" : cost ? "Vượt ngân sách" : "—"}</b></div></div>`;
        })
        .join("") || blank("Chưa có dự án.")
    }</div>` +
    table(
      `<div class="op-between">Khoản chi · ${money(totalMoney(rows, "amount"))} ${select("decision", "Mọi trạng thái", ctx.states.costs)} ${select("category", "Mọi danh mục", Object.fromEntries(spendingCategories.map((c) => [c, c])))}</div>`,
      ["Nội dung", "Dự án", "Danh mục", "Ngày chi", "Số tiền", "Trạng thái"],
      rows.map(
        (c) =>
          `<tr><td>${action(c.id, c.title)}</td><td>${code(c)}</td><td>${esc(c.category)}</td><td>${date(c.date)}</td><td><b>${money(c.amount)}</b></td><td><span class="op-chip op-${{ APPROVED: "DONE", PENDING: "REVIEW", REJECTED: "HIGH" }[c.status]}">${ctx.states.costs[c.status]}</span></td></tr>`,
      ),
    ) +
    `<div class="op-between op-panel op-title"> ${ctx.data.lockedThrough ? "Đã khóa đến tháng " + esc(ctx.data.lockedThrough.split("-").reverse().join("/")) : "Chưa khóa kỳ chi phí"} <button class="op-link" data-act="lock">Khóa kỳ</button></div>
    <p>Chỉ các khoản đã duyệt mới trừ vào ngân sách. Mở khoản chi để duyệt hoặc từ chối. Muốn sửa khoản đã duyệt, chuyển về Chờ duyệt và lưu trước.</p>`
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
  if (button.dataset.act) return;
  if (button.dataset.opPage === "next" && ctx.next != null)
    cursors.push(ctx.next);
  if (button.dataset.opPage === "prev" && cursors.length > 1) cursors.pop();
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
  if (!card || card.draggable === false) return;
  dragged = ctx.items.find((t) => t.id === +card.dataset.opId);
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
