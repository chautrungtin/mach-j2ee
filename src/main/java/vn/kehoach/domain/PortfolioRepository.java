package vn.kehoach.domain;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
class PortfolioRepository {
    private final NamedParameterJdbcTemplate db;

    PortfolioRepository(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    Map<String, Object> snapshot() {
        Map<String, Object> data = new LinkedHashMap<>();
        for (Register register : Register.values()) {
            data.put(register.name(), db.queryForList(register.read + " ORDER BY id", Map.of()));
        }
        data.put("events", db.query("""
            SELECT id,actor,action,occurred_at FROM events ORDER BY id DESC LIMIT 100
            """, (rs,n) -> Map.of("id",rs.getLong(1),"actor",rs.getString(2),
                "action",rs.getString(3),"date",rs.getTimestamp(4).toInstant())));
        return data;
    }

    Map<String,Object> find(Register register, long id, boolean lock) {
        return db.queryForMap(register.read + " WHERE id=:id" + (lock ? " FOR UPDATE" : ""), Map.of("id",id));
    }

    boolean hasOutsideTasks(long id, LocalDate start, LocalDate end) {
        return !db.queryForList("""
            SELECT id FROM tasks WHERE project_id=:id AND (start_date < :start OR end_date > :end) LIMIT 1
            """, Map.of("id",id,"start",start,"end",end)).isEmpty();
    }

    long create(Register register, Map<String,Object> fields) {
        var keys = new GeneratedKeyHolder();
        db.update(register.insert, new MapSqlParameterSource(fields), keys, new String[]{"id"});
        return Objects.requireNonNull(keys.getKey()).longValue();
    }

    boolean replace(Register register, Map<String,Object> fields) {
        return db.update(register.update, fields) == 1;
    }

    boolean delete(Register register, long id, long version) {
        return db.update("DELETE FROM " + register.name() + " WHERE id=:id AND version=:version",
            Map.of("id",id,"version",version)) == 1;
    }

    void audit(String actor, String verb, Register register, long id, Map<String,Object> fields) {
        String action = verb + " " + register.label + " “" + fields.getOrDefault("name",fields.get("title")) + "”";
        db.update("""
            INSERT INTO events(actor,action,entity_type,entity_id) VALUES (:actor,:action,:type,:id)
            """, Map.of("actor",actor,"action",action,"type",register.name(),"id",id));
    }
}
