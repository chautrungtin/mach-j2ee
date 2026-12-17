const hours = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const priorities = { HIGH: "Cao", MEDIUM: "Vừa", LOW: "Thấp" };
const isoPlus = (iso, delta) =>
  new Date(Date.parse(iso) + delta * 86400000).toISOString().slice(0, 10);
const stamp = () =>
  new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "short",
    timeStyle: "short",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date());

// A report is a current snapshot. The chosen date changes the due-date window only.
export function report(projectId, ctx) {
  const { esc, date, today, money, api, admin, icon, states, toast } = ctx;
  const asDate = (d) => (d ? esc(date(d)) : "—");
  const amount = (n) => money(BigInt(n));
  const duration = (n) => hours.format(n) + " giờ";
  const pendingColor = "r-attention";
  const projectLinks = (target) =>
    target.startsWith("pm/")
      ? `#pm/${projectId}/${target.slice(3)}`
      : `#${target}/${projectId}`;
  let generation = 0;
  function table(name, headings, rows, target) {
    return `<section class="r-section">
    <div class="r-row"><h3>${name}</h3><a href="${projectLinks(target)}">Xem chi tiết ${icon("arrow-up-right", 14)}</a></div>
    ${
      rows.length
        ? `<table><thead><tr>${headings.map((h) => `<th scope="col">${h}</th>`).join("")}</tr></thead>
     <tbody>${rows.map((row) => `<tr>${row.map((text, i) => `<td data-title="${headings[i]}">${text}</td>`).join("")}</tr>`).join("")}</tbody></table>`
        : '<p class="r-empty">Không có mục nào.</p>'
    }
    </section>`;
  }
  function agenda(label, items, type) {
    return table(
      label,
      ["Nội dung", "Phụ trách", type === "DECISION" ? "Ngày ghi" : "Thời hạn"],
      items.map((item) => [
        `<strong>${esc(item.title)}</strong>${item.description ? `<p>${esc(item.description)}</p>` : ""}${item.resolution ? `<p>Kết luận · ${esc(item.resolution)}</p>` : ""}`,
        esc(item.person),
        asDate(item.end || item.start),
      ]),
      "pm/" + type,
    );
  }
  function work(label, items) {
    return table(
      label,
      ["Công việc", "Phụ trách", "Thời hạn", "Ưu tiên", "Trạng thái"],
      items.map((item) => [
        esc(item.title),
        esc(item.person),
        asDate(item.end),
        priorities[item.priority],
        states.tasks[item.status],
      ]),
      "tasks",
    );
  }
  function draw(r) {
    const { all, done, late } = r.counts;
    const percent = all ? Math.round((done / all) * 100) : 0;
    const overBudget = admin && BigInt(r.approved) > BigInt(r.budget);
    const highRisk = r.risks.some((item) => item.score >= 15);
    const watches = [];
    if (late)
      watches.push(late + " công việc chưa hoàn tất trước " + asDate(r.on));
    if (highRisk) watches.push("Có rủi ro chưa đóng từ 15 điểm");
    if (overBudget) watches.push("Chi phí đã duyệt vượt ngân sách");
    if (+r.spent > +r.hours) watches.push("Giờ đã làm vượt dự kiến");
    const badge = watches.length
      ? "Cần chú ý"
      : all
        ? "Chưa có cảnh báo"
        : "Chưa có công việc";
    const criteria =
      "Tiêu chí cảnh báo gồm việc quá hạn, rủi ro từ 15 điểm, giờ làm vượt dự kiến" +
      (admin ? " và chi phí đã duyệt vượt ngân sách." : ".");
    const period = asDate(r.on) + " – " + asDate(r.weekEnd);
    return `<article class="r-paper">
   <div class="r-banner">
      <div><small>BÁO CÁO TUẦN · ${esc(r.code)}</small><h2>${esc(r.name)}</h2><p>Lịch dự án · ${asDate(r.start)} – ${asDate(r.end)}</p></div>
      <div><small>Khoảng theo dõi</small><strong>${period}</strong></div>
   </div>
   <div class="r-current">Cập nhật lúc ${stamp()} (giờ Việt Nam). Báo cáo dùng dữ liệu hiện tại. Ngày chọn xác định việc quá hạn và việc đến hạn trong 7 ngày.</div>
   <section class="r-section">
     <div class="r-row"><h3>Tình hình dự án</h3><strong class="r-badge ${watches.length ? pendingColor : ""}">${badge}</strong></div>
     <div class="r-grid">
      <div><small>Hoàn tất</small><b>${done} / ${all}</b>${all ? `<span class="r-progress"><i style="width:${percent}%"></i></span> ${percent}%` : ""}</div>
      <div><small>Quá hạn</small><b>${late} việc</b></div>
      <div><small>Giờ dự kiến</small><b>${duration(r.hours)}</b></div>
      <div><small>Đã làm</small><b>${duration(r.spent)}</b></div>
     </div>
     ${watches.length ? `<ul class="r-alerts">${watches.map((text) => `<li>${text}</li>`).join("")}</ul>` : ""}
     <p class="r-note">${criteria}</p>
   </section>
   ${
     admin
       ? `<section class="r-section">
     <div class="r-row"><h3>Ngân sách dự án</h3><a href="#costs/${projectId}">Xem chi phí ${icon("arrow-up-right", 14)}</a></div>
     <div class="r-grid">
       <div><small>Ngân sách</small><b>${amount(r.budget)}</b></div>
       <div><small>Đã duyệt</small><b>${amount(r.approved)}</b></div>
       <div><small>Chờ duyệt</small><b>${amount(r.pending)}</b></div>
       <div><small>Còn lại sau duyệt</small><b class="${overBudget ? "r-negative" : ""}">${amount(BigInt(r.budget) - BigInt(r.approved))}</b></div>
     </div>
   </section>`
       : ""
   }
   <p class="r-current">Mỗi danh sách hiển thị tối đa 10 mục. Bảng nhân sự hiển thị toàn bộ người được phân công.</p>
   ${work("Công việc quá hạn", r.overdue)}
   ${work("Đến hạn trong 7 ngày", r.upcoming)}
   ${agenda("Mốc dự án chưa hoàn thành", r.milestones, "MILESTONE")}
   ${table(
     "Rủi ro chưa đóng",
     ["Rủi ro", "Điểm", "Phụ trách", "Ứng phó"],
     r.risks.map((item) => [
       esc(item.title),
       `<strong class="${item.score >= 15 ? "r-negative" : ""}">${esc(item.score)}</strong>`,
       esc(item.person),
       esc(item.response || "—"),
     ]),
     "risks",
   )}
   ${agenda("Vướng mắc đang mở", r.issues, "ISSUE")}
   ${agenda("Thay đổi chờ duyệt", r.changes, "CHANGE")}
   ${agenda("Quyết định gần nhất", r.decisions, "DECISION")}
   ${table(
     "Phân công trong dự án",
     ["Thành viên", "Đã xong / Tổng việc", "Dự kiến", "Đã làm"],
     r.people.map((p) => [
       esc(p.name),
       p.done + " / " + p.total,
       duration(p.hours),
       duration(p.spent),
     ]),
     "people",
   )}
   </article>`;
  }
  function mount() {
    const root = document.getElementById("weekly-report");
    if (!root) return;
    const form = root.querySelector("form");
    const output = root.querySelector("#report-output");
    const field = form.elements.on;
    const print = form.querySelector("[data-print]");
    const download = form.querySelector("[data-download]");
    let filename = "";
    async function load() {
      if (!field.reportValidity()) {
        generation++;
        output.removeAttribute("aria-busy");
        output.textContent = "Hãy chọn ngày theo dõi hợp lệ.";
        print.disabled = download.disabled = true;
        return;
      }
      const token = ++generation;
      print.disabled = download.disabled = true;
      output.setAttribute("aria-busy", "true");
      output.textContent = "Đang tổng hợp báo cáo…";
      try {
        const r = await api(
          "/api/report/" + projectId + "?on=" + encodeURIComponent(field.value),
        );
        if (token !== generation || !root.isConnected) return;
        output.innerHTML = draw(r);
        filename = "Bao-cao-tuan-" + r.code + "-" + r.on;
        print.disabled = download.disabled = false;
      } catch (err) {
        if (token === generation)
          output.innerHTML = `<p role="alert">${esc(err.message)}</p><button id="r-retry">Thử lại</button>`;
      } finally {
        if (token === generation) output.removeAttribute("aria-busy");
      }
    }
    form.onsubmit = (e) => {
      e.preventDefault();
      load();
    };
    field.onchange = load;
    root.onclick = (e) => {
      const button = e.target.closest("button");
      if (!button) return;
      if (button.id === "r-retry") return load();
      if (button.dataset.move) {
        field.value =
          button.dataset.move === "now"
            ? today()
            : isoPlus(field.value || today(), +button.dataset.move);
        load();
      }
    };
    print.onclick = () => window.print();
    download.onclick = async () => {
      // Standalone copy is read-only and contains only the fields rendered for this role.
      const paper = output.querySelector(".r-paper").cloneNode(true);
      const name = filename;
      paper.querySelectorAll("a").forEach((link) => link.remove());
      try {
        const res = await fetch("report.css");
        if (!res.ok) throw Error("Không thể tải mẫu báo cáo.");
        const css = await res.text();
        const html = `<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'"><title>${esc(name)}</title><style>${css}</style><body class="r-file">${paper.outerHTML}</body></html>`;
        const a = document.createElement("a");
        a.href = URL.createObjectURL(
          new Blob([html], { type: "text/html;charset=utf-8" }),
        );
        a.download = name + ".html";
        a.click();
        setTimeout(() => URL.revokeObjectURL(a.href), 3000);
      } catch (err) {
        toast(err.message);
      }
    };
    load();
  }
  queueMicrotask(mount);
  return `<div id="weekly-report">
   <form class="r-tools">
     <label>Từ ngày<input type="date" min="1900-01-01" max="9998-12-31" required name="on" value="${today()}"></label>
     <div><button type="button" data-move="-7" aria-label="Tuần trước">${icon("chevron-left")}</button><button type="button" data-move="now">Hôm nay</button><button type="button" data-move="7" aria-label="Tuần sau">${icon("chevron-right")}</button></div>
     <span class="grow"></span>
     <button type="button" data-download disabled>${icon("download", 16)} Tải HTML</button>
     <button type="button" class="primary" data-print disabled>In / Lưu PDF</button>
   </form>
   <div id="report-output" aria-live="polite"></div>
 </div>`;
}
