// Project records have different workflows, so the type defines fields and initial status.
const kinds = {
  MILESTONE: ["Mốc dự án", "OPEN", true, "Mục tiêu và điều kiện hoàn thành"],
  SPRINT: ["Đợt phát triển", "OPEN", true, "Mục tiêu của đợt phát triển"],
  ISSUE: ["Vướng mắc", "OPEN", true, "Ảnh hưởng và cách xử lý dự kiến"],
  CHANGE: [
    "Yêu cầu thay đổi",
    "PENDING",
    true,
    "Lý do, tác động đến phạm vi, lịch và chi phí",
  ],
  STAKEHOLDER: [
    "Bên liên quan",
    "OPEN",
    false,
    "Vai trò, mức ảnh hưởng và cách trao đổi",
  ],
  MEETING: [
    "Cuộc họp",
    "OPEN",
    false,
    "Người tham dự, nội dung và việc cần làm",
  ],
  DECISION: ["Quyết định", "LOGGED", false, "Bối cảnh và căn cứ lựa chọn"],
  QUALITY: [
    "Kiểm soát chất lượng",
    "PENDING",
    true,
    "Tiêu chí, kết quả và bằng chứng kiểm tra",
  ],
  LESSON: [
    "Bài học kinh nghiệm",
    "OPEN",
    false,
    "Điều đã xảy ra và đề xuất cho lần sau",
  ],
  DELIVERABLE: [
    "Sản phẩm bàn giao",
    "PENDING",
    true,
    "Phạm vi bàn giao và tiêu chí nghiệm thu",
  ],
  UPDATE: [
    "Báo cáo tiến độ",
    "LOGGED",
    false,
    "Kết quả, trở ngại và kế hoạch tiếp theo",
  ],
  TIME: ["Phiếu ghi giờ", "PENDING", false, "Nội dung công việc đã thực hiện"],
  COMMENT: ["Bình luận", "LOGGED", false, "Nội dung trao đổi"],
};
const statuses = {
  OPEN: "Đang mở",
  PENDING: "Chờ duyệt",
  CLOSED: "Đã đóng",
  APPROVED: "Đã duyệt",
  REJECTED: "Từ chối",
  LOGGED: "Đã ghi",
};
const colors = {
  OPEN: "blue",
  PENDING: "gold",
  CLOSED: "green",
  APPROVED: "green",
  REJECTED: "red",
  LOGGED: "neutral",
};
const canAdd = (session, type) =>
  (type && session.role === "ADMIN") ||
  (session.role === "MEMBER" && ["ISSUE", "TIME", "COMMENT"].includes(type));
const initial = (type) => kinds[type][1];
const available = (type) =>
  !type
    ? Object.keys(statuses)
    : initial(type) === "OPEN"
      ? ["OPEN", "CLOSED"]
      : initial(type) === "PENDING"
        ? ["PENDING", "APPROVED", "REJECTED"]
        : ["LOGGED"];
const chip = (status) =>
  `<span class="pm-tag pm-${colors[status]}">${statuses[status]}</span>`;
const active = (row) => ["OPEN", "PENDING"].includes(row.status);
const titleFor = (items, key) => items[key]?.[0] || "";
export function pmLabel(key, value) {
  if (key === "type" && Object.hasOwn(kinds, value))
    return titleFor(kinds, value);
  if (key === "status" && Object.hasOwn(statuses, value))
    return statuses[value];
  return null;
}

export function pm(projectId, ctx) {
  const {
    api,
    esc,
    data,
    session,
    icon,
    admin,
    avatar,
    date,
    modal,
    today,
    taskMap,
  } = ctx;
  const project = data.projects.find((p) => p.id === projectId);
  const people = new Map(data.people.map((p) => [p.id, p]));
  const [, , preset, linkedId] = location.hash.slice(1).split("/");
  let taskId =
    Number.isSafeInteger(+linkedId) && +linkedId > 0 ? +linkedId : null;
  let type = Object.hasOwn(kinds, preset) ? preset : "";
  let page = 0,
    generation = 0,
    debounce;
  const choices = Object.keys(kinds).filter((k) => canAdd(session, k));
  const typeOptions = (keys, value) =>
    keys
      .map(
        (k) =>
          `<option value="${k}" ${value === k ? "selected" : ""}>${kinds[k][0]}</option>`,
      )
      .join("");
  const taskNames = new Map();
  if (taskId && taskMap.get(taskId)?.projectId === projectId)
    taskNames.set(taskId, taskMap.get(taskId).title);
  const taskLabel = (id) => taskNames.get(id) || "Công việc #" + id;
  let root;
  const rows = new Map();
  function cards(result) {
    const start = page * result.size;
    const pages = Math.max(1, Math.ceil(result.total / result.size));
    const items = result.items
      .map((row) => {
        const p = people.get(row.personId);
        const ids =
          row.type === "SPRINT" ? row.taskIds : row.taskId ? [row.taskId] : [];
        const overdue = row.end && active(row) && row.end < today();
        const taskText =
          ids.length > 1
            ? ids.length + " công việc"
            : ids.length
              ? taskLabel(ids[0])
              : "";
        return `<button class="pm-row" data-record="${row.id}">
      <span class="pm-record-title"><small>${kinds[row.type][0]} · #${row.id}</small><strong>${esc(row.title)}</strong>${taskText ? `<small>${icon("list-checks", 14)} ${esc(taskText)}</small>` : ""}</span>
      <span class="pm-owner">${avatar(p)} ${esc(p?.name || "—")}</span>
      <span class="pm-date ${overdue ? "danger" : ""}">${date(row.start)}${row.end ? " – " + date(row.end) : ""}${row.hours ? ` · ${row.hours.toLocaleString("vi-VN")} giờ` : ""}</span>
      ${chip(row.status)}${icon("chevron-right", 16)}
    </button>`;
      })
      .join("");
    return `<div class="pm-line"><h2>Danh sách hồ sơ <small>· ${result.total}</small></h2>
      <span class="pm-pages"><button aria-label="Trang trước" data-page="-1" ${page ? "" : "disabled"}>${icon("chevron-left")}</button> ${page + 1} / ${pages}
      <button aria-label="Trang sau" data-page="1" ${start + result.items.length < result.total ? "" : "disabled"}>${icon("chevron-right")}</button></span></div>
      ${items || '<div class="pm-empty">Chưa có hồ sơ trong phạm vi đã chọn.</div>'}`;
  }
  async function load() {
    const own = ++generation;
    const box = root.querySelector("#pm-results");
    const params = new URLSearchParams({ projectId, page, size: 20 });
    const status = root.querySelector("#pm-state").value;
    const q = root.querySelector("#pm-search").value.trim();
    for (const [key, value] of Object.entries({ type, status, q, taskId }))
      if (value) params.set(key, value);
    box.setAttribute("aria-busy", "true");
    try {
      const result = await api("/api/pm?" + params);
      if (own !== generation || !root.isConnected) return;
      if (!result.items.length && page > 0) {
        page--;
        return load();
      }
      rows.clear();
      result.items.forEach((row) => rows.set(row.id, row));
      for (const [id, name] of Object.entries(result.taskTitles || {}))
        taskNames.set(+id, name);
      box.innerHTML = cards(result);
    } catch (err) {
      if (own === generation)
        box.innerHTML = `<p role="alert">${esc(err.message)}</p><button id="pm-retry">Thử lại</button>`;
    } finally {
      if (own === generation) box.removeAttribute("aria-busy");
    }
  }
  function sync() {
    const state = root.querySelector("#pm-state");
    state.innerHTML =
      '<option value="">Mọi trạng thái</option>' +
      available(type)
        .map((key) => `<option value="${key}">${statuses[key]}</option>`)
        .join("");
    const add = root.querySelector("#pm-add");
    if (add)
      add.innerHTML =
        icon("plus") +
        " " +
        (canAdd(session, type)
          ? "Thêm " + kinds[type][0].toLowerCase()
          : "Thêm hồ sơ");
  }
  function mount() {
    root = document.getElementById("pm-hub");
    if (!root) return;
    sync();
    root.querySelector("#pm-kind").onchange = (e) => {
      type = e.target.value;
      sync();
      page = 0;
      load();
    };
    root.querySelector("#pm-state").onchange = () => {
      page = 0;
      load();
    };
    root.querySelector("#pm-search").oninput = () => {
      clearTimeout(debounce);
      generation++;
      page = 0;
      debounce = setTimeout(() => {
        if (root.isConnected) load();
      }, 240);
    };
    root.onclick = (e) => {
      const button = e.target.closest("button");
      if (!button) return;
      if (button.id === "pm-add") return create();
      if (button.id === "pm-retry") return load();
      if (button.dataset.record) return view(rows.get(+button.dataset.record));
      if (button.dataset.page) {
        page += +button.dataset.page;
        load();
      }
    };
    load();
  }
  function create() {
    if (!data.people.length)
      return ctx.toast("Hãy thêm nhân sự trước khi tạo hồ sơ.");
    if (canAdd(session, type)) return editor(type);
    modal(
      "Thêm hồ sơ",
      `<p>Chọn loại hồ sơ cho dự án ${esc(project.name)}.</p><div class="pm-choices">${choices.map((k) => `<button data-kind="${k}">${kinds[k][0]}${icon("chevron-right", 15)}</button>`).join("")}</div>`,
    );
    document.querySelector(".pm-choices").onclick = (e) => {
      const option = e.target.closest("[data-kind]");
      if (option) editor(option.dataset.kind);
    };
  }
  function view(row) {
    if (!row) return;
    const frozen =
      row.type === "TIME" && row.start.slice(0, 7) <= data.lockedThrough;
    const editable = admin && active(row) && !frozen;
    const ids =
      row.type === "SPRINT" ? row.taskIds : row.taskId ? [row.taskId] : [];
    const canApprove = editable && row.status === "PENDING";
    modal(
      kinds[row.type][0] + " #" + row.id,
      `<section class="pm-detail">
      <div class="pm-line"><small>${esc(project.name)}</small>${chip(row.status)}</div>
      <h3>${esc(row.title)}</h3>
      <p>${esc(row.description || "Chưa có nội dung chi tiết.")}</p>
      <dl><dt>Phụ trách</dt><dd>${esc(people.get(row.personId)?.name)}</dd>
      <dt>Thời gian</dt><dd>${date(row.start)}${row.end ? " – " + date(row.end) : ""}${row.hours ? " · " + row.hours.toLocaleString("vi-VN") + " giờ" : ""}</dd>
      <dt>Người ghi</dt><dd>${esc(row.author)}</dd></dl>
      ${ids.length ? `<h4>Công việc liên kết</h4><ul>${ids.map((id) => `<li>${esc(taskLabel(id))}</li>`).join("")}</ul>` : ""}
      ${row.resolution ? `<h4>Kết luận</h4><p>${esc(row.resolution)}</p>` : ""}
      ${frozen ? "<small>Kỳ này đã khóa.</small>" : ""}
      ${
        editable
          ? `<form id="pm-decision">
      
      <label>Kết luận <textarea name="resolution" required maxlength="2000" placeholder="Nêu lý do khi đóng hoặc xét duyệt hồ sơ"></textarea></label>
      <div role="alert" class="danger"></div><div class="pm-line"><button type="button" class="danger" id="pm-delete">Xóa</button><button type="button" id="pm-edit">Sửa</button>
      <span class="grow"></span>${row.status === "OPEN" ? '<button value="CLOSED" class="primary">Đóng hồ sơ</button>' : `<button value="REJECTED" class="danger">Từ chối</button>${canApprove ? '<button value="APPROVED" class="primary">Duyệt</button>' : ""}`}</div></form>`
          : ""
      }
      </section>`,
    );
    if (!editable) return;
    const form = document.getElementById("pm-decision");
    form.querySelector("#pm-edit").onclick = () => editor(row.type, row);
    form.querySelector("#pm-delete").onclick = () => {
      if (confirm("Xóa hồ sơ “" + row.title + "”?"))
        submit(form, row, "DELETE");
    };
    form.onsubmit = (e) => {
      e.preventDefault();
      const status = e.submitter?.value;
      if (!status) return;
      const resolution = form.elements.resolution.value.trim();
      if (!resolution) {
        form.querySelector("[role=alert]").textContent = "Hãy ghi kết luận.";
        return;
      }
      if (
        confirm(
          "Xác nhận “" +
            statuses[status] +
            "”? Hồ sơ sẽ không thể sửa hoặc xóa.",
        )
      )
        submit(form, { ...row, status, resolution }, "PUT");
    };
  }
  async function submit(form, payload, method) {
    if (form.dataset.saving) return;
    form.dataset.saving = "true";
    const endpoint =
      "/api/pm" +
      (payload.id ? "/" + payload.id : "") +
      (method === "DELETE" ? "?version=" + payload.version : "");
    try {
      await api(endpoint, method, method === "DELETE" ? null : payload);
      if (form.isConnected) form.closest("dialog").close();
      if (root.isConnected) {
        if (method === "POST") {
          const linked =
            payload.taskId === taskId || payload.taskIds?.includes(taskId);
          if (taskId && !linked) {
            taskId = null;
            root.querySelector(".pm-filter")?.remove();
            history.replaceState(null, "", "#pm/" + projectId);
          }
          type = payload.type;
          root.querySelector("#pm-kind").value = type;
          root.querySelector("#pm-search").value = "";
          sync();
          page = 0;
        }
        await load();
        ctx.toast(method === "DELETE" ? "Đã xóa hồ sơ" : "Đã lưu hồ sơ");
      }
    } catch (err) {
      form.querySelector("[role=alert]").textContent = err.message;
    } finally {
      delete form.dataset.saving;
    }
  }
  function editor(kind, row) {
    const [name, status, deadline, hint] = kinds[kind];
    const within = ["SPRINT", "MILESTONE"].includes(kind);
    const when = today();
    const start =
      row?.start ||
      (within && when < project.start
        ? project.start
        : within && when > project.end
          ? project.end
          : when);
    const bounds = within ? `min="${project.start}" max="${project.end}"` : "";
    const personId = admin ? row?.personId : session.personId;
    const memberMismatch =
      !admin &&
      kind === "TIME" &&
      taskId &&
      taskMap.get(taskId)?.personId !== session.personId;
    const ids = new Set(
      row
        ? kind === "SPRINT"
          ? row.taskIds
          : row.taskId
            ? [row.taskId]
            : []
        : taskId && !memberMismatch
          ? [taskId]
          : [],
    );
    modal(
      (row ? "Sửa " : "Thêm ") + name.toLowerCase(),
      `<form id="editor" class="pm-form">
      <small class="wide">${esc(project.name)} · ${statuses[status]}${status === "LOGGED" ? " · Không thể sửa hoặc xóa sau khi ghi." : ""}</small>
      <label class="wide">Tiêu đề<input name="title" value="${esc(row?.title)}" required maxlength="240"></label>
      <label class="wide">Nội dung<textarea name="description" maxlength="4000" placeholder="${hint}">${esc(row?.description)}</textarea></label>
      <label>Phụ trách<select required name="personId" ${admin ? "" : "disabled"}>${data.people.map((p) => `<option value="${p.id}" ${p.id === personId ? "selected" : ""}>${esc(p.name)}</option>`).join("")}</select></label>
      <label>${deadline ? "Bắt đầu" : "Ngày ghi nhận"}<input required type="date" name="start" ${bounds} value="${start}"></label>
      ${deadline ? `<label>Hạn hoàn thành<input required type="date" name="end" ${bounds} value="${row?.end || start}"></label>` : ""}
      ${kind === "TIME" ? `<label>Giờ đã làm<input type="number" name="hours" required min="0.01" max="24" step="0.01" value="${row?.hours ?? 1}"></label>` : ""}
      <div class="wide" id="pm-picker"></div>
      <div class="wide danger" role="alert"></div>
      <div class="wide pm-line"><span class="grow"></span><button data-act="close" type="button">Hủy</button><button class="primary">Lưu hồ sơ</button></div></form>`,
    );
    const form = document.querySelector(".pm-form");
    const required = ["TIME", "COMMENT"].includes(kind);
    const multiple = kind === "SPRINT";
    const picker = form.querySelector("#pm-picker");
    picker.innerHTML = `<fieldset><legend>${multiple ? "Công việc trong đợt" : "Liên kết công việc"}${required ? " (bắt buộc)" : ""}</legend>
     <div class="pm-selected"></div><input type="search" maxlength="200" placeholder="Tìm công việc trong dự án…" aria-label="Tìm công việc trong dự án">
     <div class="pm-options"></div></fieldset>`;
    const found = picker.querySelector(".pm-options"),
      chosen = picker.querySelector(".pm-selected"),
      q = picker.querySelector("input");
    const showChosen = () => {
      chosen.innerHTML = [...ids]
        .map(
          (id) =>
            `<button type="button" data-drop="${id}" title="Bỏ liên kết">${esc(taskLabel(id))}${icon("x", 14)}</button>`,
        )
        .join("");
    };
    let serial = 0,
      timeout;
    async function search(after = 0) {
      const request = ++serial;
      const params = new URLSearchParams({
        projectId,
        limit: 15,
        after,
        q: q.value.trim(),
      });
      if (kind === "TIME" && !admin) params.set("personId", session.personId);
      try {
        const result = await api("/api/tasks-page?" + params);
        if (request !== serial || !form.isConnected) return;
        if (!after) found.replaceChildren();
        found.querySelector("[data-more]")?.remove();
        for (const t of result.items) {
          taskNames.set(t.id, t.title);
          found.insertAdjacentHTML(
            "beforeend",
            `<button type="button" data-task="${t.id}">#${t.id} · ${esc(t.title)}</button>`,
          );
        }
        if (result.next != null)
          found.insertAdjacentHTML(
            "beforeend",
            `<button type="button" data-more="${result.next}">Xem thêm</button>`,
          );
        if (!found.children.length)
          found.textContent = "Không tìm thấy công việc phù hợp.";
        showChosen();
      } catch (err) {
        if (request === serial) found.textContent = err.message;
      }
    }
    picker.onclick = (e) => {
      const b = e.target.closest("button");
      if (!b) return;
      if (b.dataset.more) return search(+b.dataset.more);
      if (b.dataset.drop) ids.delete(+b.dataset.drop);
      if (b.dataset.task) {
        if (!multiple) ids.clear();
        ids.add(+b.dataset.task);
      }
      showChosen();
    };
    q.onkeydown = (e) => {
      if (e.key === "Enter") e.preventDefault();
    };
    q.oninput = () => {
      clearTimeout(timeout);
      serial++;
      timeout = setTimeout(() => search(), 200);
    };
    showChosen();
    if (!ids.size || multiple) search();
    else
      q.onfocus = () => {
        if (!found.children.length) search();
      };
    if (deadline) {
      form.elements.start.onchange = () => {
        const input = form.elements.end;
        input.min = form.elements.start.value;
        if (input.value < input.min) input.value = input.min;
      };
      form.elements.start.onchange();
    }
    form.onsubmit = (e) => {
      e.preventDefault();
      const values = Object.fromEntries(new FormData(form));
      const error = form.querySelector("[role=alert]");
      if (required && !ids.size) {
        error.textContent = "Hãy chọn công việc liên kết.";
        return;
      }
      if (ids.size > 200) {
        error.textContent = "Mỗi đợt có tối đa 200 công việc.";
        return;
      }
      const payload = {
        ...values,
        type: kind,
        projectId,
        status,
        personId: admin ? +values.personId : session.personId,
        ...(row ? { id: row.id, version: row.version } : {}),
        ...(multiple ? { taskIds: [...ids] } : { taskId: [...ids][0] ?? null }),
        ...(kind === "TIME" ? { hours: +values.hours } : {}),
      };
      submit(form, payload, row ? "PUT" : "POST");
    };
  }
  queueMicrotask(mount);
  return `<section id="pm-hub">
   <div class="panel pm-toolbar">
     <div class="pm-line">
       <label class="pm-find">${icon("search", 17)}<input id="pm-search" type="search" maxlength="160" aria-label="Tìm hồ sơ" placeholder="Tìm hồ sơ…"></label>
       <select id="pm-kind" aria-label="Loại hồ sơ"><option value="">Mọi loại hồ sơ</option>${typeOptions(Object.keys(kinds), type)}</select>
       <select id="pm-state" aria-label="Trạng thái"></select>
       ${choices.length ? '<button class="primary" id="pm-add">Thêm hồ sơ</button>' : ""}
     </div>
     ${taskId ? `<a class="pm-filter" href="#pm/${projectId}" title="Bỏ lọc công việc">${esc(taskLabel(taskId))} ${icon("x", 15)}</a>` : ""}
     <p>${admin ? "Mở hồ sơ để sửa, đóng hoặc xét duyệt. Hồ sơ đã kết luận được giữ nguyên để đối chiếu." : session.role === "MEMBER" ? "Bạn có thể ghi giờ, báo vướng mắc và bình luận. Hãy kiểm tra nội dung trước khi gửi." : "Bạn có thể xem hồ sơ và kết luận của dự án."}</p>
   </div>
   <section id="pm-results" class="panel" aria-live="polite">Đang tải hồ sơ…</section>
 </section>`;
}
