package vn.kehoach;

import java.util.concurrent.ThreadLocalRandom;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class AuthLimits {
    private static final long WINDOW = 600_000L;
    private final JdbcTemplate db;

    AuthLimits(JdbcTemplate db) { this.db=db; }

    private boolean reserve(String key,int limit,long now) {
        db.update("INSERT INTO auth_limits VALUES (?,?,0) ON CONFLICT DO NOTHING",key,now+WINDOW);
        return db.update("""
            UPDATE auth_limits SET attempts=CASE WHEN deadline<=? THEN 1 ELSE attempts+1 END,
            deadline=CASE WHEN deadline<=? THEN ? ELSE deadline END
            WHERE subject_key=? AND (deadline<=? OR attempts<?)
            """,now,now,now+WINDOW,key,now,limit)==1;
    }

    public boolean login(String ip,String username) {
        long now=System.currentTimeMillis();
        if (ThreadLocalRandom.current().nextInt(100)==0)
            db.update("DELETE FROM auth_limits WHERE deadline<=?",now);
        return reserve("ip:"+ip,30,now) && reserve("user:"+username,5,now);
    }

    public void succeeded(String ip,String username) {
        db.update("UPDATE auth_limits SET attempts=attempts-1 WHERE subject_key=? AND attempts>0","ip:"+ip);
        db.update("DELETE FROM auth_limits WHERE subject_key=?","user:"+username);
    }

    public boolean password(String username) {
        return reserve("password:"+username,5,System.currentTimeMillis());
    }
}
