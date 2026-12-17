import { charter } from "./charter.js";
export function plans(projectId, ctx) {
  if (!projectId)
    return '<section class="panel">Chọn một dự án để lập kế hoạch.</section>';
  const { api, esc, date, toast, admin, money, icon } = ctx,
    url = "/api/plans/" + projectId;
  const target = "plan-root";
  let model,
    root,
    currentPage = 0,
    filter = "all",
    query = "",
    loading = false;
  const pretty = (d) => (d ? date(d) : "—");
  const diff = (a, b) => Math.round((Date.parse(a) - Date.parse(b)) / 86400000);
  const signed = (n) => (n > 0 ? "+" + n : String(n));
  const pageSize = 40;
  const options = (rows) =>
    rows
      .map((t) => `<option value="${t.id}">#${t.id} · ${esc(t.title)}</option>`)
      .join("");
  function draw() {
    const { items, end, finish, versions, selected, links, removed } = model;
    const index = new Map(items.map((t) => [t.id, t]));
    const base = versions.find((b) => b.id === selected);
    const late = finish ? diff(finish, end) : 0;
    const critical = items.filter((t) => t.projection.slack === 0);
    const blocked = items.filter((t) => t.blocked && t.status !== "DONE");
    const changed = items.filter(
      (t) =>
        base &&
        (!t.baseline ||
          t.variance ||
          t.hoursDelta ||
          t.start !== t.baseline.start),
    );
    const summary = [
      [
        "Hoàn thành dự kiến",
        pretty(finish),
        late > 0 ? "Trễ " + late + " ngày" : "Hạn " + pretty(end),
      ],
      ["Trên đường găng", critical.length, "Không còn ngày dự phòng"],
      ["Chờ việc trước", blocked.length, links.length + " liên kết"],
      [
        "Thay đổi phạm vi",
        base
          ? `+${items.filter((t) => !t.baseline).length} / −${removed.length}`
          : "—",
        base ? "Việc thêm / việc bỏ" : "Chưa chốt kế hoạch",
      ],
    ];
    root.innerHTML = `<div class="pl-metrics">${summary.map(([title, value, note], i) => `<div class="panel"><small>${title}</small><strong>${value}</strong><small class="${!i && late > 0 ? "danger" : ""}">${note}</small></div>`).join("")}</div>
      <section class="panel pl-controls">
      <div class="pl-head"><h2>So sánh kế hoạch</h2>
      ${base ? `<select aria-label="Kế hoạch gốc" id="pl-version">${versions.map((b) => `<option value="${b.id}" ${selected === b.id ? "selected" : ""}>${esc(b.label)} · ${new Date(b.created).toLocaleDateString("vi-VN")}</option>`).join("")}</select>` : ""}
      <span class="grow"></span><button id="pl-print">${icon("download")} In báo cáo</button></div>
      ${base ? `<p>Hạn dự án so với bản gốc <b>${signed(diff(end, base.end))} ngày</b>${admin ? ` · Chênh lệch ngân sách <b>${money(BigInt(model.budget) - BigInt(base.budget))}</b>` : ""} · ${changed.length} việc mới hoặc đã đổi lịch, đổi thời lượng.</p>` : "<p>Chốt một bản gốc để đối chiếu thời hạn, số giờ và phạm vi sau mỗi lần điều chỉnh.</p>"}
      ${admin && items.length ? `<details><summary>Chốt bản kế hoạch mới</summary><form id="pl-capture"><input aria-label="Tên bản kế hoạch" name="label" maxlength="100" required placeholder="Ví dụ · Kế hoạch được duyệt lần 1"><button class="primary">Chốt kế hoạch</button></form><small>Bản đã chốt được giữ lại để so sánh và không thể sửa.</small></details>` : ""}
      ${removed.length ? `<details><summary>${removed.length} việc đã bỏ</summary>${removed.map((r) => `<p>#${r.id} · ${esc(r.title)} · ${pretty(r.end)} · ${r.hours} giờ</p>`).join("")}</details>` : ""}
      <details id="pl-links"><summary>Quan hệ phụ thuộc (${links.length})</summary>
      ${
        admin && items.length > 1
          ? `<form id="pl-add">
        <label>Hoàn thành trước<select name="predecessor">${options(items)}</select></label>
        <label>Tiếp theo<select name="successor">${options(items.slice(1).concat(items[0]))}</select></label>
        <label>Chờ thêm (ngày)<input type="number" name="lag" value="0" min="0" max="365" required></label>
        <button class="primary">${icon("plus")} Liên kết</button></form>`
          : ""
      }
      ${links.map((edge, i) => `<div class="pl-relation"><span>${esc(index.get(edge.predecessor)?.title)}</span>${icon("arrow-right")}<span>${esc(index.get(edge.successor)?.title)}</span><small>+${edge.lag} ngày</small>${admin ? `<button data-unlink="${i}" aria-label="Gỡ liên kết ${i + 1}">${icon("trash-2")}</button>` : ""}</div>`).join("") || "<p>Chưa có liên kết. Việc sau bắt đầu sớm nhất vào ngày kế tiếp khi việc trước kết thúc.</p>"}</details></section>
      <section class="panel"><div class="pl-head"><h2>Lịch dự kiến</h2><span class="grow"></span>
      <select id="pl-filter" aria-label="Lọc công việc">${Object.entries({
        all: "Tất cả công việc",
        critical: "Đường găng",
        blocked: "Chờ việc trước",
        changed: "Thay đổi",
      })
        .map(
          ([v, t]) =>
            `<option value="${v}" ${filter === v ? "selected" : ""}>${t}</option>`,
        )
        .join("")}</select>
      <input id="pl-query" aria-label="Tìm công việc" value="${esc(query)}" placeholder="Tìm công việc"></div>
      <p>Tính theo ngày lịch và ngày bắt đầu đã đặt. Liên kết chỉ thay đổi dự báo. Lịch giao việc gốc được giữ nguyên.</p>
      <div id="pl-table"></div></section>`;
    const el = (s) => root.querySelector(s);
    const table = () => {
      const list = { all: items, critical, blocked, changed }[filter].filter(
        (t) =>
          t.title
            .toLocaleLowerCase("vi")
            .includes(query.toLocaleLowerCase("vi")),
      );
      const total = Math.max(1, Math.ceil(list.length / pageSize));
      currentPage = Math.min(total - 1, currentPage);
      const page = list.slice(
        currentPage * pageSize,
        (currentPage + 1) * pageSize,
      );
      el("#pl-table").innerHTML =
        `<div class="pl-scroll"><table><thead><tr><th>Công việc</th><th>Hạn đã đặt</th><th>Dự kiến xong</th><th>Dự phòng</th><th>So với bản gốc</th></tr></thead><tbody>
      ${
        page
          .map(
            (
              t,
            ) => `<tr><td><b>${esc(t.title)}</b>${t.blocked ? `<small class="danger">${t.status === "DONE" ? "Việc trước chưa xong" : "Đang chờ"}</small>` : ""}</td><td>${pretty(t.end)}</td>
      <td class="${t.end < t.projection.end ? "danger" : ""}">${pretty(t.projection.end)}</td>
      <td>${t.projection.slack ? `${t.projection.slack} ngày` : '<span class="pl-critical">Đường găng</span>'}</td>
      <td>${!base ? "—" : !t.baseline ? "Việc mới" : `<span title="Hạn gốc ${pretty(t.baseline.end)}">${signed(t.variance)} ngày · ${signed(t.hoursDelta)} giờ</span>`}</td></tr>`,
          )
          .join("") ||
        '<tr><td colspan="5">Không có công việc phù hợp.</td></tr>'
      }
      </tbody></table></div><div class="pl-foot"><small>${list.length} công việc · Trang ${currentPage + 1}/${total}</small><button id="pl-prev" aria-label="Trang trước" ${currentPage ? "" : "disabled"}>${icon("chevron-left")}</button><button id="pl-next" aria-label="Trang sau" ${currentPage + 1 < total ? "" : "disabled"}>${icon("chevron-right")}</button></div>`;
      el("#pl-prev").onclick = () => {
        currentPage--;
        table();
      };
      el("#pl-next").onclick = () => {
        currentPage++;
        table();
      };
    };
    table();
    el("#pl-print").onclick = () => {
      if (items.length > pageSize) toast("Bản in gồm các hàng đang hiển thị.");
      window.print();
    };
    el("#pl-filter").onchange = (e) => {
      filter = e.target.value;
      currentPage = 0;
      table();
    };
    el("#pl-query").oninput = (e) => {
      query = e.target.value;
      currentPage = 0;
      table();
    };
    if (base) el("#pl-version").onchange = (e) => load(e.target.value);
    if (el("#pl-capture"))
      el("#pl-capture").onsubmit = (e) => {
        e.preventDefault();
        mutate("/baseline", "POST", Object.fromEntries(new FormData(e.target)));
      };
    if (el("#pl-add"))
      el("#pl-add").onsubmit = (e) => {
        e.preventDefault();
        const values = Object.fromEntries(
          [...new FormData(e.target)].map(([k, v]) => [k, +v]),
        );
        if (values.predecessor === values.successor)
          return toast("Chọn hai công việc khác nhau.");
        mutate("/links", "POST", values);
      };
    root.querySelectorAll("[data-unlink]").forEach(
      (b) =>
        (b.onclick = () => {
          if (confirm("Gỡ quan hệ phụ thuộc giữa hai công việc?"))
            mutate(
              "/links?" + new URLSearchParams(links[+b.dataset.unlink]),
              "DELETE",
            );
        }),
    );
  }
  async function mutate(path, method, data) {
    if (loading) return;
    loading = true;
    try {
      await api(url + path, method, data);
      if (!root.isConnected) return;
      await load(path === "/baseline" ? null : model.selected);
      if (path.startsWith("/links") && root.querySelector("#pl-links"))
        root.querySelector("#pl-links").open = true;
      toast("Đã lưu kế hoạch.");
    } catch (err) {
      toast(err.message);
    } finally {
      loading = false;
    }
  }
  let round = 0;
  async function load(baseline) {
    const request = ++round;
    try {
      const response = await api(
        url + (baseline ? "?baseline=" + baseline : ""),
      );
      if (!root.isConnected || request !== round) return;
      model = response;
      draw();
    } catch (err) {
      if (root.isConnected) root.textContent = err.message;
    }
  }
  requestAnimationFrame(() => {
    root = document.getElementById(target);
    if (root && +root.dataset.project === projectId) load();
  });
  return `<div id="${target}" data-project="${projectId}">Đang tính lịch dự án…</div>${charter(projectId,ctx)}`;
}
