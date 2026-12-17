package vn.kehoach;

import java.util.*;
import org.springframework.boot.*;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

final class AccountPrincipal extends User {
    final long version;
    final Long personId;
    AccountPrincipal(String username,String hash,String role,boolean enabled,Long personId,long version) {
        super(username,hash,enabled,true,true,true,List.of(new SimpleGrantedAuthority("ROLE_"+role)));
        this.version = version;
        this.personId = personId;
    }
}

@Component
@Order(2)
class AccountDirectory implements UserDetailsService, ApplicationRunner {
    static final String USERNAME = "[a-z][a-z0-9_-]{2,39}";
    private final JdbcTemplate db;
    private final Environment env;
    private final BCryptPasswordEncoder bcrypt;

    AccountDirectory(JdbcTemplate db,Environment env,BCryptPasswordEncoder bcrypt) {
        this.db=db;
        this.env=env;
        this.bcrypt=bcrypt;
    }

    public UserDetails loadUserByUsername(String username) {
        return db.query("SELECT * FROM accounts WHERE username=?", (rs,i) ->
            new AccountPrincipal(rs.getString("username"),rs.getString("password_hash"),rs.getString("user_role"),
                rs.getBoolean("enabled"),rs.getObject("person_id",Long.class),rs.getLong("version")),username)
            .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Không thể đăng nhập."));
    }

    boolean active(AccountPrincipal principal) {
        // Also reject sessions whose role or linked employee changed outside the account UI.
        String role=principal.getAuthorities().iterator().next().getAuthority().substring("ROLE_".length());
        return Boolean.TRUE.equals(db.queryForObject(
            """
            SELECT EXISTS (SELECT 1 FROM accounts WHERE username=? AND enabled AND version=?
                          AND user_role=? AND person_id IS NOT DISTINCT FROM ?)
            """, Boolean.class,principal.getUsername(),principal.version,role,principal.personId));
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        boolean demo=env.matchesProfiles("demo");
        if (demo == env.matchesProfiles("prod")) throw new IllegalStateException("Chọn một cấu hình demo hoặc prod.");
        // Serialize first boot across replicas even when there are no account rows yet.
        db.update("INSERT INTO auth_limits VALUES ('bootstrap',?,0) ON CONFLICT DO NOTHING",Long.MAX_VALUE);
        db.queryForObject("SELECT attempts FROM auth_limits WHERE subject_key='bootstrap' FOR UPDATE",Integer.class);
        if (db.queryForObject("SELECT COUNT(*) FROM accounts",Long.class)>0) return;
        String username=demo?"admin":env.getRequiredProperty("KH_ADMIN_USER");
        String hash=demo?bcrypt.encode("DuAn@2026"):env.getRequiredProperty("KH_ADMIN_HASH");
        if (!username.matches(USERNAME) || !hash.matches("\\$2[aby]\\$(12|13|14)\\$[./A-Za-z0-9]{53}"))
            throw new IllegalStateException("Kiểm tra tên quản trị viên hoặc mã băm bcrypt.");
        db.update("INSERT INTO accounts(username,password_hash,user_role) VALUES (?,?,'ADMIN')",username,hash);
        if (!demo) return;
        var first = db.queryForList("SELECT person_id,project_id FROM tasks ORDER BY id LIMIT 1");
        if (first.isEmpty()) return;
        Object owner=first.getFirst().get("person_id");
        Long viewer=db.queryForObject("SELECT MIN(id) FROM people WHERE id<>?",Long.class,owner);
        for (String login: List.of("member","viewer")) {
            if (login.equals("viewer") && viewer==null) continue;
            db.update("INSERT INTO accounts(username,password_hash,user_role,person_id) VALUES (?,?,?,?)",
                login,bcrypt.encode("DuAn@2026"),login.toUpperCase(Locale.ROOT),login.equals("member")?owner:viewer);
            db.update("INSERT INTO project_members VALUES (?,?)",login,first.getFirst().get("project_id"));
        }
    }
}
