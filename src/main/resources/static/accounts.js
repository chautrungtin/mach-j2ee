const roles = {
  ADMIN: "Quản trị viên",
  MEMBER: "Thành viên",
  VIEWER: "Chỉ xem",
};
const passwordHint = "Dùng ít nhất 12 ký tự, tối đa 72 byte UTF-8.";
const passwordFields = (
  optional = false,
) => `<label>Mật khẩu mới${optional ? " (nếu đổi)" : ""}<input type="password" name="password" autocomplete="new-password" ${optional ? "" : "required"} minlength="12"></label>
  <label>Nhập lại mật khẩu<input type="password" name="confirm" autocomplete="new-password" ${optional ? "" : "required"}></label>
  <small class="wide">${passwordHint} Sau khi lưu, các phiên đăng nhập của tài khoản sẽ bị thu hồi.</small>`;
const actions =
  '<div class="danger wide" role="alert"></div><div class="line wide"><span class="grow"></span><button type="button" data-act="close">Hủy</button><button class="primary">Lưu thay đổi</button></div>';

function bindForm(submit) {
  const f = document.querySelector("#editor");
  f.onsubmit = async (event) => {
    event.preventDefault();
    const button = f.querySelector(".primary");
    if (button.disabled) return;
    button.disabled = true;
    const fields = new FormData(f);
    try {
      if (fields.get("password") !== fields.get("confirm"))
        throw Error("Mật khẩu nhập lại chưa khớp.");
      if (new TextEncoder().encode(fields.get("password")).length > 72)
        throw Error(passwordHint);
      await submit(fields);
    } catch (err) {
      f.querySelector("[role=alert]").textContent = err.message;
    } finally {
      button.disabled = false;
    }
  };
}

export function changePassword({ modal, api }) {
  modal(
    "Đổi mật khẩu",
    `<form id="editor"><label class="wide">Mật khẩu hiện tại<input required type="password" name="current" autocomplete="current-password"></label>${passwordFields()}${actions}</form>`,
  );
  bindForm(async (fields) => {
    await api("/api/password", "PUT", {
      currentPassword: fields.get("current"),
      newPassword: fields.get("password"),
    });
    location.replace("/");
  });
}

export function accountList({ data, esc, avatar, session, icon }) {
  const persons = new Map(data.people.map((p) => [p.id, p]));
  const accounts = data.accounts || [];
  return `<div class="op-view"><section class="op-panel">
  <div class="op-title">Quyền truy cập · ${accounts.length}</div>
  <div class="op-scroll"><table><thead><tr><th>Tài khoản</th><th>Vai trò</th><th>Nhân sự</th><th>Phạm vi dự án</th><th>Trạng thái</th><th></th></tr></thead><tbody>
  ${accounts
    .map(
      (
        a,
      ) => `<tr><td><button class="op-link op-flex" data-act="account" data-user="${esc(a.username)}">${avatar({ name: a.username, id: a.personId })} ${esc(a.username)}${session.user === a.username ? " (bạn)" : ""}</button></td>
   <td>${roles[a.role]}</td><td>${esc(persons.get(a.personId)?.name || "—")}</td>
   <td>${a.role === "ADMIN" ? "Tất cả" : a.projectIds.length + " dự án"}</td>
   <td><span class="op-chip ${a.enabled ? "op-DONE" : "op-HIGH"}">${a.enabled ? "Hoạt động" : "Đã khóa"}</span></td>
   <td><div class="op-flex"><button data-act="account" data-user="${esc(a.username)}" aria-label="Chỉnh sửa ${esc(a.username)}">${icon("pencil")}</button>
   ${a.enabled && session.user !== a.username ? `<button class="op-red" data-act="revoke" data-user="${esc(a.username)}">Khóa</button>` : ""}</div></td></tr>`,
    )
    .join("")}
  </tbody></table></div></section><p>Chọn tên đăng nhập để thay đổi vai trò, dự án hoặc đặt lại mật khẩu. Khóa tài khoản sẽ thu hồi quyền truy cập và giữ lại lịch sử thao tác.</p></div>`;
}

export function accountEditor({ data, api, esc, modal, session, refresh }, a) {
  const self = a?.username === session.user;
  const linked = new Set(
    data.accounts
      .filter((u) => u.username !== a?.username)
      .map((u) => u.personId),
  );
  const available = data.people.filter((p) => !linked.has(p.id));
  const username = a?.username || "";
  modal(
    a ? "Quyền truy cập" : "Tạo tài khoản",
    `<form id="editor">
    <label>Tên đăng nhập<input name="username" autocomplete="off" required pattern="[a-z][a-z0-9_\\-]{2,39}" title="Từ 3 đến 40 ký tự, bắt đầu bằng chữ thường, chỉ dùng chữ thường không dấu, số, dấu gạch ngang và gạch dưới" value="${esc(username)}" ${a ? "readonly" : ""}></label>
    <label>Vai trò<select name="role" ${self ? "disabled" : ""}>${["VIEWER", "MEMBER", "ADMIN"].map((role) => `<option value="${role}" ${a?.role === role ? "selected" : ""}>${roles[role]}</option>`).join("")}</select></label>
    <label>Nhân sự liên kết<select name="personId"><option value="">Chưa liên kết</option>${available.map((p) => `<option value="${p.id}" ${a?.personId === p.id ? "selected" : ""}>${esc(p.name)}</option>`).join("")}</select></label>
    <label>Trạng thái<select name="enabled" ${self ? "disabled" : ""}><option value="true">Hoạt động</option><option value="false" ${a && !a.enabled ? "selected" : ""}>Đã khóa</option></select></label>
    <small class="wide" id="access-note"></small>
    <fieldset class="wide access-projects"><legend>Dự án được phép truy cập</legend>${data.projects.map((p) => `<label><input type="checkbox" name="projects" value="${p.id}" ${a?.projectIds.includes(p.id) ? "checked" : ""}>${esc(p.code)} · ${esc(p.name)}</label>`).join("") || "Chưa có dự án."}</fieldset>
    ${self ? "" : passwordFields(!!a)}${actions}</form>`,
  );
  const f = document.querySelector("#editor");
  const sync = () => {
    const admin = f.elements.role.value === "ADMIN";
    f.querySelector("fieldset").hidden = admin;
    f.elements.personId.required = !admin;
    f.querySelector("#access-note").textContent = admin
      ? "Quản trị viên được xem và sửa mọi dự án, tài chính và tài khoản."
      : "Mỗi tài khoản cần liên kết với một nhân sự riêng. Chỉ chọn những dự án người này được phép xem.";
  };
  f.elements.role.onchange = sync;
  sync();
  bindForm(async (fields) => {
    const role = f.elements.role.value;
    const payload = {
      username: fields.get("username"),
      role,
      personId: +fields.get("personId") || null,
      enabled: f.elements.enabled.value === "true",
      projectIds: role === "ADMIN" ? [] : fields.getAll("projects").map(Number),
      ...(a ? { version: a.version } : {}),
      ...(fields.get("password") ? { password: fields.get("password") } : {}),
    };
    if (
      role === "ADMIN" &&
      a?.role !== "ADMIN" &&
      !confirm("Cấp toàn quyền quản trị cho " + payload.username + "?")
    )
      return;
    await api(
      "/api/accounts" + (a ? "/" + encodeURIComponent(username) : ""),
      a ? "PUT" : "POST",
      payload,
    );
    if (self) return location.replace("/");
    await refresh();
  });
}

export async function revoke({ api, refresh }, a) {
  if (
    !confirm(
      "Khóa tài khoản " + a.username + " và kết thúc các phiên đăng nhập?",
    )
  )
    return;
  await api(
    "/api/accounts/" + encodeURIComponent(a.username) + "?version=" + a.version,
    "DELETE",
  );
  await refresh();
}
