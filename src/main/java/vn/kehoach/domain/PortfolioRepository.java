package vn.kehoach.domain;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;

@Repository
class PortfolioRepository {
    private final NamedParameterJdbcTemplate db;
    private final ObjectMapper mapper;

    PortfolioRepository(NamedParameterJdbcTemplate db,ObjectMapper mapper) {
        this.db=db;
        this.mapper=mapper;
    }

    List<Map<String,Object>> events() {
        return db.query("""
            SELECT id,actor,action,occurred_at,old_values,new_values FROM events ORDER BY id DESC LIMIT 100
            """, (rs,n) -> Map.<String,Object>of("id",rs.getLong(1),"actor",rs.getString(2),
                "action",rs.getString(3),"date",rs.getTimestamp(4).toInstant(),
                "before",decode(rs.getString(5)),"after",decode(rs.getString(6))));
    }

    LocalDate ledger(boolean lock) {
        return db.queryForObject("SELECT closed_on FROM ledger WHERE id=1"+(lock?" FOR UPDATE":""),
                Map.of(),LocalDate.class);
    }

    Map<String,Object> find(Register register, long id, boolean lock) {
        return db.queryForMap(register.read + " WHERE id=:id" + (lock ? " FOR UPDATE" : ""), Map.of("id",id));
    }

    boolean hasOutsideTasks(long id, LocalDate start, LocalDate end) {
        return !db.queryForList("""
            SELECT id FROM tasks WHERE project_id=:id AND (start_date < :start OR end_date > :end)
            UNION ALL SELECT id FROM pm_records WHERE project_id=:id AND entry_type IN ('MILESTONE','SPRINT')
                 AND (start_date < :start OR end_date > :end) LIMIT 1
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

    private String encode(Map<String,Object> row) {
        var safe=new TreeMap<>(row);
        safe.keySet().retainAll(Set.of("id","version","projectId","personId","start","end","status",
            "hours","spent","priority","budget","amount","category","date","impact","probability",
            "rate","capacity","closedOn","code","predecessor","successor","lag"));
        try { return mapper.writeValueAsString(safe); }
        catch(JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    private Object decode(String json) {
        if(json==null) return Map.of();
        try { return mapper.readTree(json); }
        catch(JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    void audit(String actor,String action,String type,long id,Map<String,Object> before,Map<String,Object> after) {
        db.update("""
            INSERT INTO events(actor,action,entity_type,entity_id,old_values,new_values)
            VALUES (:actor,:action,:type,:id,:old,:new)
            """, Map.of("actor",actor,"action",action,"type",type,"id",id,
                "old",encode(before),"new",encode(after)));
    }
}
