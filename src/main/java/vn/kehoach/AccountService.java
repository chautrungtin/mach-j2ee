package vn.kehoach;

import java.nio.charset.StandardCharsets;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class AccountService {
    record Input(@NotNull @Pattern(regexp=AccountDirectory.USERNAME) String username,
                 @NotNull @Pattern(regexp="ADMIN|MEMBER|VIEWER") String role,
                 @Positive Long personId,@NotNull Boolean enabled,
                 @NotNull @Size(max=1000) Set<@NotNull @Positive Long> projectIds,
                 @PositiveOrZero Long version,String password) {}
    record View(String username,String role,Long personId,boolean enabled,long version,List<Long> projectIds) {}
    record Password(@NotBlank String currentPassword,@NotBlank String newPassword) {}

    private final JdbcTemplate db;
    private final AccessScope scope;
    private final BCryptPasswordEncoder bcrypt;
    private final AccountDirectory directory;
    private final ObjectMapper mapper;

    AccountService(JdbcTemplate db, AccessScope scope, BCryptPasswordEncoder bcrypt, AccountDirectory directory,
                   ObjectMapper mapper) {
        this.db=db;
        this.scope=scope;
        this.bcrypt=bcrypt;
        this.directory=directory;
        this.mapper=mapper;
    }

    @Transactional(readOnly=true)
    public Collection<View> accounts() {
        requireAdmin();
        return select(null).values();
    }

    private void requireAdmin() {
        if (!scope.admin()) throw new AccessDeniedException("Chỉ quản trị viên được quản lý tài khoản.");
    }

    private Map<String,View> select(String target) {
        var users=new LinkedHashMap<String,View>();
        String sql="""
            SELECT a.username, a.user_role, a.person_id, a.enabled, a.version, m.project_id
            FROM accounts a LEFT JOIN project_members m ON m.username=a.username
            """;
        if (target!=null) sql+=" WHERE a.username=?";
        db.query(sql+" ORDER BY a.username,m.project_id",rs -> {
            String name=rs.getString(1);
            if (!users.containsKey(name)) users.put(name,new View(name,rs.getString(2),rs.getObject(3,Long.class),
                rs.getBoolean(4),rs.getLong(5),new ArrayList<>()));
            Long projectId=rs.getObject(6,Long.class);
            if (projectId!=null) users.get(name).projectIds().add(projectId);
        },target==null ? new Object[0] : new Object[]{target});
        return users;
    }

    private void lockAdministration() {
        db.queryForObject("SELECT attempts FROM auth_limits WHERE subject_key='bootstrap' FOR UPDATE",Integer.class);
        var actor=SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (actor instanceof AccountPrincipal p && !directory.active(p)) throw new Conflict();
    }

    private String hash(String password) {
        if (password==null || password.isBlank() || password.codePointCount(0,password.length())<12 ||
            password.getBytes(StandardCharsets.UTF_8).length>72) throw new IllegalArgumentException();
        return bcrypt.encode(password);
    }

    private void audit(String action,String name,View before) {
        View after=select(name).get(name);
        db.update("""
            INSERT INTO events(actor,action,entity_type,entity_id,old_values,new_values)
            VALUES (?,?,'accounts',0,?,?)
            """,scope.username(),action+" “"+name+"”",before==null?null:mapper.valueToTree(before).toString(),
            mapper.valueToTree(after).toString());
    }

    public void save(String name,Input form) {
        requireAdmin();
        boolean create=name==null;
        if (create) name=form.username();
        if (!name.equals(form.username()) || (!form.role().equals("ADMIN") && form.personId()==null)
            || (!create && form.version()==null)
            || (name.equals(scope.username()) && (!form.enabled() || !form.role().equals("ADMIN"))))
            throw new IllegalArgumentException();
        boolean reset=create || (form.password()!=null && !form.password().isEmpty());
        // Even administrators must prove their current password when changing it themselves.
        if (reset && name.equals(scope.username())) throw new IllegalArgumentException();
        String encoded=reset ? hash(form.password()) : null;
        lockAdministration();
        View before=select(name).get(name);
        if (create) {
            db.update("INSERT INTO accounts(username,user_role,person_id,enabled,password_hash) VALUES (?,?,?,?,?)",
                name,form.role(),form.personId(),form.enabled(),encoded);
        } else {
            if (db.update("""
                UPDATE accounts SET user_role=?,person_id=?,enabled=?,password_hash=coalesce(?,password_hash),
                version=version+1 WHERE username=? AND version=?
                """,form.role(),form.personId(),form.enabled(),encoded,name,form.version())!=1) throw new Conflict();
            db.update("DELETE FROM project_members WHERE username=?",name);
        }
        String key=name;
        db.batchUpdate("INSERT INTO project_members(username,project_id) VALUES (?,?)",form.projectIds().stream()
            .map(id -> new Object[]{key,id}).toList());
        audit(create?"Tạo tài khoản":reset?"Cập nhật tài khoản và đặt lại mật khẩu":"Cập nhật tài khoản",name,before);
    }

    public void disable(String name,long version) {
        requireAdmin();
        if (name.equals(scope.username())) throw new IllegalArgumentException();
        lockAdministration();
        View before=select(name).get(name);
        if (db.update("UPDATE accounts SET enabled=false, version=version+1 WHERE username=? AND version=?",
                name,version)!=1) throw new Conflict();
        audit("Vô hiệu hóa tài khoản",name,before);
    }

    public void password(Password form) {
        String name=scope.username();
        var account=(AccountPrincipal)directory.loadUserByUsername(name);
        if (form.currentPassword().getBytes(StandardCharsets.UTF_8).length>72 ||
            !bcrypt.matches(form.currentPassword(),account.getPassword()) ||
            form.currentPassword().equals(form.newPassword())) throw new IllegalArgumentException();
        String encoded=hash(form.newPassword());
        lockAdministration();
        View before=select(name).get(name);
        if (db.update("UPDATE accounts SET password_hash=?,version=version+1 WHERE username=? AND version=? AND enabled",
            encoded,name,account.version)!=1) throw new Conflict();
        audit("Đổi mật khẩu",name,before);
    }

    static class Conflict extends RuntimeException {}
}
