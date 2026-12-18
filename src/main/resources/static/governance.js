const status = { PENDING: "Chờ duyệt", APPROVED: "Đã duyệt", REJECTED: "Từ chối", SUSPENDED: "Tạm dừng" };
const action = { APPROVED: "Phê duyệt", REJECTED: "Từ chối", SUSPENDED: "Tạm dừng" };
const risk = { LOW: "Thấp", MEDIUM: "Trung bình", HIGH: "Cao" };
const classes = { PUBLIC: "Công khai", INTERNAL: "Nội bộ", RESTRICTED: "Hạn chế · không được phép" };
const checks = {
  criteriaMet: "Kết quả đáp ứng các tiêu chí đã nêu",
  dataChecked: "Đã kiểm tra nguồn, quyền sử dụng và phạm vi dữ liệu",
  humanChecked: "Người phụ trách đã trực tiếp rà soát kết quả",
};
const stamp = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh", dateStyle: "short", timeStyle: "short",
});
const opts = (map) => Object.entries(map).map(([v, label]) =>
  `<option value="${v}"${v === "RESTRICTED" ? " disabled" : ""}>${label}</option>`).join("");
const warning = "Chỉ ghi mô tả và mã tham chiếu. Không nhập khóa truy cập, thông tin cá nhân hay dữ liệu hạn chế.";

export function governance(root, projectId, page, {api, data, esc, session, icon, modal, toast}) {
  let rows = page.items, sequence = 0, debounce;
  let cursors = [null];
  const project = data.projects.find(p => p.id === projectId);
  const find = selector => root.querySelector(selector);
  const badge = (s) => `<span class="gov-badge gov-${esc(s)}">${status[s]}</span>`;
  root.innerHTML = `
    <div class="panel gov-intro">
      <div><h2>Kiểm soát việc sử dụng AI</h2>
        <p>Ghi nhận mục đích, rủi ro và bằng chứng. Một quản trị viên khác phải xét duyệt trước khi áp dụng.</p>
        <small>Sổ này không gửi dữ liệu đến dịch vụ AI.</small></div>
      <button class="primary" id="gov-create">${icon("plus")}Lập đề xuất</button>
    </div>
    <div id="gov-summary" aria-label="Thống kê toàn dự án"></div>
    <section class="panel">
      <div class="gov-filters">
        <label>Tìm đề xuất<input id="gov-find" maxlength="160" type="search" placeholder="Tên, công cụ, người phụ trách"></label>
        <label>Trạng thái<select id="gov-status"><option value="">Tất cả</option>${opts(status)}</select></label>
        <label>Rủi ro<select id="gov-risk"><option value="">Tất cả</option>${opts(risk)}</select></label>
        <button id="gov-reset">Xóa bộ lọc</button>
      </div>
      <p id="gov-count" role="status"></p>
      <div id="gov-list"></div>
      <div class="gov-actions" id="gov-pager"><button id="gov-prev">Trang trước</button><button id="gov-next">Trang sau</button></div>
    </section>`;
  const term = find("#gov-find"), state = find("#gov-status"), level = find("#gov-risk");
  function draw() {
    const q = term.value.toLowerCase().trim();
    const shown = page.summary.total > 50 ? rows : rows.filter(r => (!state.value || r.status === state.value)
      && (!level.value || r.risk === level.value)
      && [r.title, r.tool, r.owner].some(v => v.toLowerCase().includes(q)));
    const matches = page.summary.total > 50 ? page.matches : shown.length;
    find("#gov-prev").disabled = cursors.length === 1;
    find("#gov-next").disabled = !page.hasMore;
    find("#gov-pager").style.display = page.hasMore || cursors.length > 1 ? "flex" : "none";
    find("#gov-count").textContent = page.summary.total
      ? `Trang ${cursors.length} · ${shown.length} / ${matches} đề xuất phù hợp`
      : "Dự án chưa có đề xuất. Chọn “Lập đề xuất” để bắt đầu.";
    find("#gov-list").innerHTML = shown.map(r => `
      <button class="gov-row" data-gov-id="${esc(r.id)}" aria-haspopup="dialog">
        <span><b>${esc(r.title)}</b><small>${esc(r.tool)} · ${esc(r.owner)}</small></span>
        <span class="gov-${esc(r.risk)}">Rủi ro ${risk[r.risk].toLowerCase()}</span>
        ${badge(r.status)} ${icon("chevron-right")}
      </button>`).join("");
  }
  function update() {
    find("#gov-summary").innerHTML = [
      ["Tổng đề xuất", page.summary.total, "list"],
      ["Chờ duyệt", page.summary.pending, "clock"],
      ["Đã duyệt", page.summary.approved, "circle-check"],
      ["Rủi ro cao", page.summary.high, "triangle-alert"],
    ].map(([label, n, glyph], i) =>
      `<div class="panel tone${i}"><i>${icon(glyph)}</i><span>${label}<strong>${n}</strong></span></div>`).join("");
    draw();
  }
  function load(next = [null], delay = 0, submittedForm = null) {
    clearTimeout(debounce);
    const current = ++sequence;
    find("#gov-list").replaceChildren();
    find("#gov-pager").style.display = "none";
    find("#gov-count").textContent = "Đang tải đề xuất…";
    const query = new URLSearchParams({projectId, paged: true,
      q: term.value.trim(), status: state.value, risk: level.value});
    if (next.at(-1)) query.set("beforeId", next.at(-1));
    const fetchPage = async () => {
      if (!root.isConnected) return;
      try {
        const result = await api("/api/governance?" + query);
        if (sequence !== current || !root.isConnected) return;
        page = result;
        rows = page.items;
        cursors = next;
        update();
      } catch (err) {
        if (sequence === current) find("#gov-count").textContent = err.message + " Hãy tải lại.";
      }
      finally {
        if (submittedForm?.isConnected) submittedForm.closest("dialog").close();
      }
    };
    if (delay) debounce = setTimeout(fetchPage, delay);
    else fetchPage();
  }
  function filter(event) {
    if (page.summary.total <= 50 && page.summary.total === rows.length) draw();
    else load([null], event?.type === "input" ? 180 : 0);
  }
  term.oninput = state.onchange = level.onchange = filter;
  find("#gov-reset").onclick = () => {
    term.value = state.value = level.value = "";
    filter();
  };
  find("#gov-prev").onclick = () => load(cursors.slice(0,-1));
  find("#gov-next").onclick = () => load([...cursors, rows.at(-1).id]);
  find("#gov-create").onclick = () => editor();
  find("#gov-list").onclick = event => {
    const button = event.target.closest("[data-gov-id]");
    if (button) detail(rows.find(r => String(r.id) === button.dataset.govId));
  };
  update();

  function detail(row) {
    const own = row.createdBy === session.user;
    const pending = row.status === "PENDING";
    const choices = pending && !own ? ["REJECTED", "APPROVED"]
      : row.status === "APPROVED" ? ["SUSPENDED"] : [];
    modal("Chi tiết đề xuất", `<div class="gov-detail">
      ${badge(row.status)}
      <h3>${esc(row.title)}</h3>
      <small>${esc(row.createdBy)} · ${stamp.format(new Date(row.createdAt))}</small>
      <dl>${[
        ["Dự án",project.name], ["Công cụ",row.tool], ["Phụ trách",row.owner],
        ["Rủi ro",risk[row.risk]], ["Dữ liệu",classes[row.dataClass]],
        ["Mục đích",row.purpose], ["Tiêu chí",row.criteria],
        ["Bằng chứng",row.evidence], ["Tham chiếu",row.reference],
      ].map(([k,v]) => `<dt>${k}</dt><dd>${esc(v)}</dd>`).join("")}</dl>
      <h3>Lịch sử xét duyệt</h3>
      ${row.history.length ? `<ol class="gov-history">${row.history.map(h => `<li>
        ${badge(h.decision)} <b>${esc(h.actor)}</b> · ${stamp.format(new Date(h.createdAt))}
        <p>${esc(h.note)}</p><p>Bằng chứng · ${esc(h.evidence)}</p>
        ${Object.entries(checks).map(([k,v]) => `<div>${h[k] ? "Đã xác nhận" : "Chưa xác nhận"} · ${v}</div>`).join("")}
      </li>`).join("")}</ol>` : "<p>Chưa có quyết định.</p>"}
      ${pending && own ? '<p class="gov-notice">Bạn đã lập đề xuất này. Cần quản trị viên khác xét duyệt.</p>' : ""}
      ${choices.length ? `<div class="gov-actions">${choices.map(v =>
        `<button data-decision="${v}" class="${v === "APPROVED" ? "primary" : "danger"}">${action[v]}</button>`).join("")}</div>`
        : pending ? "" : '<p>Để điều chỉnh nội dung, hãy lập đề xuất mới.</p>'}
    </div>`);
    document.querySelectorAll(".gov-detail [data-decision]").forEach(b => {
      b.onclick = () => editor(row, b.dataset.decision);
    });
  }

  function editor(row, decision) {
    const title = row ? action[decision] : "Gửi xét duyệt";
    const input = (k, label) => `<label>${label}<input name="${k}" required maxlength="160"></label>`;
    const area = (k, label) => `<label class="wide">${label}<textarea name="${k}" required maxlength="2000"></textarea></label>`;
    const fields = row ? `
      ${area("note", "Căn cứ quyết định")}
      ${area("evidence", "Bằng chứng đối soát")}
      <fieldset class="wide"><legend>Kiểm tra trước khi quyết định</legend>
        ${Object.entries(checks).map(([k,v]) =>
          `<label><input type="checkbox" name="${k}" ${decision === "APPROVED" ? "required" : ""}>${v}</label>`).join("")}
      </fieldset>` : `
      ${input("title","Tên đề xuất")}${input("tool","Công cụ và phiên bản")}
      ${input("owner","Người phụ trách")}
      <label>Mức rủi ro<select name="risk" required><option value="">Chọn mức</option>${opts(risk)}</select></label>
      <label class="wide">Phân loại dữ liệu<select name="dataClass" required><option value="">Chọn loại</option>${opts(classes)}</select></label>
      ${area("purpose","Mục đích sử dụng")}${area("criteria","Tiêu chí nghiệm thu")}
      ${area("evidence","Bằng chứng kiểm tra")}${area("reference","Mã hoặc tài liệu tham chiếu")}`;
    modal(row ? title + " đề xuất" : "Lập đề xuất", `
      <form id="gov-editor">
        <div class="wide gov-notice"><b>${esc(row ? row.title : project.name)}</b><br>${warning}</div>
        ${fields}
        <div class="danger wide" role="alert"></div>
        <div class="gov-actions wide">
          <button type="button" id="gov-back">${row ? "Quay lại" : "Hủy"}</button>
          <button class="primary">${title}</button>
        </div>
      </form>`);
    const form = document.querySelector("#gov-editor");
    const submit = form.querySelector(".primary");
    const back = form.querySelector("#gov-back");
    back.onclick = () => row ? detail(row) : form.closest("dialog").close();
    form.onsubmit = async e => {
      e.preventDefault();
      if (submit.disabled) return;
      const values = new FormData(form);
      const payload = row ? {
        version: row.version, decision, note: values.get("note").trim(), evidence: values.get("evidence").trim(),
        ...Object.fromEntries(Object.keys(checks).map(k => [k, values.has(k)])),
      } : { projectId, ...Object.fromEntries([...values].map(([k,v]) => [k,v.trim()])) };
      const alert = form.querySelector("[role=alert]");
      if (Object.values(payload).includes("")) {
        alert.textContent = "Cần điền đủ nội dung, không chỉ nhập khoảng trắng.";
        return;
      }
      submit.disabled = back.disabled = true;
      alert.textContent = "";
      try {
        await api("/api/governance" + (row ? "/" + row.id + "/review" : ""), "POST", payload);
        if (!root.isConnected) return;
        if (form.isConnected) {
          term.value = state.value = level.value = "";
        }
        load([null], 0, form);
        toast(row ? "Đã lưu quyết định" : "Đã gửi đề xuất");
      } catch (err) {
        alert.textContent = err.message;
        submit.disabled = back.disabled = false;
      }
    };
  }
}
