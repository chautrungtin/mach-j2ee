package vn.kehoach;

import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class AccessScope {
    private final JdbcTemplate db;
    public AccessScope(JdbcTemplate db) { this.db = db; }
    private Authentication auth() { return SecurityContextHolder.getContext().getAuthentication(); }
    public String username() { return auth() == null ? "" : auth().getName(); }
    private boolean has(String role) {
        return auth()!=null && auth().getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }
    public boolean admin() { return has("ROLE_ADMIN"); }
    public boolean member() { return has("ROLE_MEMBER"); }
    public Long personId() {
        if (auth()==null) return null;
        if (auth().getPrincipal() instanceof AccountPrincipal p) return p.personId;
        return db.queryForObject("SELECT max(person_id) FROM accounts WHERE username=? AND enabled",Long.class,username());
    }
    public boolean canSee(long projectId) {
        return admin() || Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM project_members WHERE username=? AND project_id=?)",
            Boolean.class,username(),projectId));
    }
    public boolean canEditTask(long projectId,long personId) {
        return admin() || (member() && Objects.equals(personId(),personId) && canSee(projectId));
    }
}
