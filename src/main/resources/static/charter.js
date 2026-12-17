let serial = 0;
export function charter(projectId, ctx) {
  if (!projectId) return "";
  const { api, esc, admin, toast, icon, data } = ctx;
  const id = "charter-" + ++serial;
  const url = "/api/charter/" + projectId;
  const fields = [
    ["purpose", "Mục tiêu kinh doanh", 1600],
    ["successCriteria", "Tiêu chí thành công", 2400],
    ["inScope", "Trong phạm vi", 2400],
    ["outScope", "Ngoài phạm vi", 2400],
  ];
  const roles = [
    ["responsible", "R", "Thực hiện"],
    ["accountable", "A", "Chịu trách nhiệm cuối cùng"],
    ["consulted", "C", "Tham vấn"],
    ["informed", "I", "Nhận thông tin"],
  ];
  let root, view, tasks;
  const person = n => esc(view.names[n] || "—");
  const one = (s) => root.querySelector(s);

  function draw() {
    const c = view.charter;
    tasks = new Map(view.tasks.map(t => [t.id,t]));
    root.innerHTML = `
      <div class="ch-head"><div><h2>Điều lệ dự án</h2>
      <small>${c.version ? "Phiên bản " + c.version + " · Nhà tài trợ · " + esc(c.sponsor) : "Xác định mục tiêu, giới hạn và trách nhiệm của từng người."}</small></div>
      ${admin ? `<button type="button" class="ch-edit">${icon(c.version ? "pencil" : "plus")} ${c.version ? "Chỉnh sửa" : "Lập điều lệ"}</button>` : ""}</div>
      ${c.version ? `<dl class="ch-grid">${fields.map(([k,title]) => `<div><dt>${title}</dt><dd>${esc(c[k])}</dd></div>`).join("")}</dl>
        <div class="ch-head"><h3>Phân rã công việc và trách nhiệm</h3><small>${c.packages.length} gói · ${view.tasks.length}/${view.total} việc đã phân nhóm</small></div>
        ${c.packages.map((p,i) => {
          const items = p.taskIds.map(n => tasks.get(n));
          const done = items.filter(t => t.status === "DONE").length;
          const hours = items.reduce((n,t) => n + t.hours,0).toLocaleString("vi-VN",{maximumFractionDigits:2});
          return `<details class="ch-package"><summary>${i+1}. ${esc(p.title)} <small>${done}/${items.length} việc hoàn tất · ${hours} giờ dự kiến</small></summary>
            <div class="ch-grid">${roles.map(([k,letter,label]) =>
              `<div class="ch-role"><b>${letter}</b><div><small>${label}</small><div>${Array.isArray(p[k]) ? p[k].map(person).join(", ") || "—" : person(p[k])}</div></div></div>`
            ).join("")}</div>
            ${items.map((t,n) => `<div class="ch-task"><b>${i+1}.${n+1}</b><span>${esc(t.title)}</span><small>${t.status === "DONE" ? "Hoàn tất · " : ""}${t.hours} giờ</small></div>`).join("")}</details>`;
        }).join("") || "<small>Chưa có gói công việc.</small>"}` : ""}`;
    if (admin) one(".ch-edit").onclick = edit;
  }

  function edit() {
    const c = view.charter;
    const staff = data.people;
    root.innerHTML=`<form class="ch-form"><div class="ch-head"><h2>Soạn điều lệ</h2><button type="button" class="ch-cancel">Hủy</button></div>
      <label>Nhà tài trợ<input name="sponsor" required maxlength="160" value="${esc(c.sponsor)}" placeholder="Người hoặc đơn vị bảo trợ"></label>
      <div class="ch-grid">${fields.map(([k,title,max])=>`<label>${title}<textarea name="${k}" required rows="3" maxlength="${max}">${esc(c[k])}</textarea></label>`).join("")}</div>
      <h3>Gói công việc và vai trò</h3>
      <p>Mỗi việc thuộc một gói. Trong từng gói, chọn người thực hiện và người chịu trách nhiệm cuối cùng khác nhau. Mỗi người chỉ đảm nhiệm một vai trò.</p>
      <div class="ch-groups"></div>
      <div class="ch-head"><button type="button" class="ch-add">${icon("plus")} Thêm gói</button>
        <button class="primary" type="submit">Lưu điều lệ</button></div><p role="alert" class="danger"></p></form>`;
    const form = one("form"), groups = one(".ch-groups"), error = one("[role=alert]");
    one(".ch-cancel").onclick=draw;
    const drafts = new Map();
    function append(group = {taskIds:[], consulted:[], informed:[]}) {
      if (drafts.size>=100) return toast("Tối đa 100 gói trong một dự án.");
      const box = document.createElement("fieldset");
      const chosen = new Set(group.taskIds);
      box.innerHTML = `<legend>Gói công việc</legend><div class="ch-head">
        <label>Tên gói<input class="ch-title" required maxlength="160" value="${esc(group.title)}"></label>
        <button type="button" class="ch-remove" aria-label="Bỏ gói công việc">${icon("trash-2")} Bỏ gói</button></div>
        <div class="ch-grid">${roles.map(([k,code,title],i) => i<2 ?
          `<label>${code} · ${title}<select name="${k}" required><option value="">Chọn người</option>
          ${staff.map(p=>`<option value="${p.id}" ${group[k]===p.id?"selected":""}>${esc(p.name)}</option>`).join("")}</select></label>` :
          `<details><summary>${code} · ${title} <small></small></summary><div class="ch-choices">${staff.map(p=>`<label><input type="checkbox" name="${k}" value="${p.id}" ${group[k].includes(p.id)?"checked":""}>${esc(p.name)}</label>`).join("")}</div></details>`
        ).join("")}</div>
        <div class="ch-selected"></div>
        <label>Tìm việc trong dự án<input type="search" maxlength="200" placeholder="Nhập tên hoặc nội dung công việc"></label>
        <div class="ch-options"></div>`;
      groups.appendChild(box);
      const el = s=>box.querySelector(s);
      drafts.set(box,()=>({
        title:el(".ch-title").value.trim(), taskIds:[...chosen],
        responsible:+el("select[name=responsible]").value, accountable:+el("select[name=accountable]").value,
        ...Object.fromEntries(["consulted","informed"].map(k=>[k,[...box.querySelectorAll('input[name='+k+']:checked')].map(n=>+n.value)]))
      }));
      const counters=()=>box.querySelectorAll("details").forEach(d=>{
        d.querySelector("small").textContent="("+d.querySelectorAll(":checked").length+")";
      });
      counters();
      box.onchange=counters;
      const query=el("input[type=search]"), options=el(".ch-options");
      let request=0, timer;
      const show=()=>{
        el(".ch-selected").innerHTML=[...chosen].map(n=>`<button type="button" data-drop="${n}" title="Bỏ khỏi gói">${esc(tasks.get(n).title)} ×</button>`).join("") || "<small>Chọn ít nhất một công việc.</small>";
      };
      const search=async(after=0)=>{
        const current=++request;
        try {
          const page=await api("/api/tasks-page?"+new URLSearchParams({projectId,q:query.value,limit:15,after}));
          if(current!==request || !box.isConnected) return;
          page.items.forEach(t=>tasks.set(t.id,t));
          options.innerHTML=page.items.map(t=>`<button type="button" data-pick="${t.id}" ${chosen.has(t.id)?"disabled":""}>+ #${t.id} · ${esc(t.title)}</button>`).join("") || "<small>Không có việc phù hợp.</small>";
          if(page.next) options.insertAdjacentHTML("beforeend",`<button type="button" data-next="${page.next}">Trang sau →</button>`);
          if(after) options.insertAdjacentHTML("beforeend","<button type='button' data-next='0'>Về đầu</button>");
        } catch(e) { if(current===request) options.textContent=e.message; }
      };
      show();
      query.onfocus=()=>{ if(!options.children.length) search(); };
      query.oninput=()=>{ request++; clearTimeout(timer); timer=setTimeout(()=>search(),220); };
      query.onkeydown=e=>{ if(e.key==="Enter"){e.preventDefault();search();} };
      box.onclick=e=>{
        const b=e.target.closest("button");
        if(!b)return;
        if(b.matches(".ch-remove")) {drafts.delete(box);box.remove();return;}
        if(b.dataset.next!==undefined)return search(+b.dataset.next);
        if(b.dataset.drop) {
          chosen.delete(+b.dataset.drop);
          const pick=el('[data-pick="'+b.dataset.drop+'"]');
          if(pick)pick.disabled=false;
        }
        if(b.dataset.pick) {
          if(chosen.size>=500)return toast("Mỗi gói có tối đa 500 công việc.");
          chosen.add(+b.dataset.pick);
          b.disabled=true;
        }
        show();
      };
      return box;
    }
    c.packages.forEach(append);
    one(".ch-add").onclick=()=>append()?.querySelector("input").focus();
    form.onsubmit=async e=>{
      e.preventDefault();
      error.textContent="";
      const packages=[...drafts.values()].map(read=>read());
      if(packages.some(g=>!g.taskIds.length)) {error.textContent="Chọn ít nhất một việc trong mỗi gói.";return;}
      const body={version:c.version,packages};
      ["sponsor",...fields.map(f=>f[0])].forEach(k=>body[k]=form.elements[k].value.trim());
      const controls=[...form.elements].filter(n=>!n.disabled);
      controls.forEach(n=>n.disabled=true);
      try {
        view=await api(url,"PUT",body);
        if(root.isConnected){draw();toast("Đã lưu điều lệ dự án.");}
      } catch(e){error.textContent=e.message;}
      finally {controls.forEach(n=>n.disabled=false);}
    };
  }

  async function load() {
    root=document.getElementById(id);
    if(!root)return;
    try {
      view=await api(url);
      if(root.isConnected)draw();
    } catch(e) {
      root.innerHTML=`<p role="alert">${esc(e.message)}</p><button>Thử lại</button>`;
      one("button").onclick=load;
    }
  }
  requestAnimationFrame(load);
  return `<section class="panel ch-panel" id="${id}" aria-label="Điều lệ dự án">Đang tải điều lệ…</section>`;
}
