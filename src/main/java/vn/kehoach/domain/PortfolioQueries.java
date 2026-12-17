package vn.kehoach.domain;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import vn.kehoach.AccessScope;

@Service
@Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
class PortfolioQueries {
    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final NamedParameterJdbcTemplate db;
    private final AccessScope access;
    private final PortfolioRepository repo;

    PortfolioQueries(NamedParameterJdbcTemplate db, AccessScope access, PortfolioRepository repo) {
        this.db=db;
        this.access=access;
        this.repo=repo;
    }

    private String projects(String key) {
        return access.admin() ? "1=1" : key+" IN (SELECT project_id FROM project_members WHERE username=:user)";
    }

    private String people(String key) {
        if (access.admin()) return "1=1";
        return "("+key+" IN (SELECT person_id FROM tasks WHERE "+projects("project_id")+
            " UNION SELECT person_id FROM risks WHERE "+projects("project_id")+
            " UNION SELECT person_id FROM pm_records WHERE "+projects("project_id")+
            " UNION SELECT person_id FROM package_roles WHERE "+projects("project_id")+
            " UNION SELECT person_id FROM accounts WHERE username=:user))";
    }

    private Map<String,Object> params() {
        return new HashMap<>(Map.of("user",access.username(),"today",LocalDate.now(ZONE)));
    }

    List<Map<String,Object>> staff() {
        var rows=db.queryForList(Register.people.read+" WHERE "+people("id")+" ORDER BY id",params());
        if (!access.admin()) rows.forEach(p -> p.remove("rate"));
        return rows;
    }

    List<Map<String,Object>> holidays() {
        String sql="""
            SELECT id AS "id", person_id AS "personId", off_date AS "date", title AS "title"
              FROM holidays WHERE person_id IS NULL OR
            """;
        var rows=db.queryForList(sql+people("person_id")+" ORDER BY off_date DESC,id",params());
        if (!access.admin()) for (var row:rows)
            if (row.get("personId")!=null) row.put("title","Nghỉ cá nhân");
        return rows;
    }

    public Map<String,Object> snapshot() {
        var data=new LinkedHashMap<String,Object>();
        var vars=params();
        var ps=db.queryForList(Register.projects.read+" WHERE "+projects("id")+" ORDER BY id",vars);
        if(!access.admin()) ps.forEach(p -> p.remove("budget"));
        data.put("projects",ps);
        data.put("people",staff());
        String scope=projects("project_id");
        data.put("tasks",db.queryForList(Register.tasks.read+" WHERE "+scope+" ORDER BY id LIMIT 100",vars));
        data.put("taskCounts",db.queryForList("""
            SELECT project_id AS "projectId",status AS "status",count(*) AS "count",
                SUM(CASE WHEN status<>'DONE' AND end_date<:today THEN 1 ELSE 0 END) AS "late"
            FROM tasks WHERE
            """+scope+" GROUP BY project_id,status ORDER BY project_id,status",vars));
        data.put("focusTasks",db.queryForList(Register.tasks.read+" WHERE "+scope+
                " AND status<>'DONE' ORDER BY end_date,id LIMIT 10",vars));
        data.put("risks",db.queryForList(Register.risks.read+" WHERE "+scope+" ORDER BY id",vars));
        data.put("holidays",holidays());
        data.put("costs",List.of());
        data.put("events",List.of());
        data.put("lockedThrough","");
        if (access.admin()) {
            var closed=repo.ledger(false);
            if(closed!=null) data.put("lockedThrough",YearMonth.from(closed).toString());
            data.put("costs",db.queryForList(Register.costs.read+" ORDER BY id",vars));
            data.put("totals",Map.of("budget",total("SELECT SUM(budget) FROM projects"),
                "spent",total("SELECT SUM(amount) FROM costs WHERE status='APPROVED'")));
            data.put("events",repo.events());
        }
        return data;
    }

    private String total(String sql) {
        var n=db.queryForObject(sql,Map.of(),java.math.BigDecimal.class);
        return n==null?"0":n.toPlainString();
    }

    public Map<String,Object> page(Long projectId,Long personId,String status,String priority,
        LocalDate from,LocalDate to,String q,boolean overdue,boolean soon,long after,int limit) {
        if(limit<1 || limit>200 || after<0 || (from!=null && to!=null && from.isAfter(to)) ||
            q.length()>200) throw new IllegalArgumentException();
        var args=params();
        String where=" WHERE "+projects("project_id")+" AND id>:after";
        args.put("after",after);
        args.put("size",limit+1);
        if(projectId!=null && projectId!=0) { where+=" AND project_id=:project"; args.put("project",projectId); }
        if(personId!=null && personId!=0) { where+=" AND person_id=:person"; args.put("person",personId); }
        if(status!=null) { where+=" AND status=:status"; args.put("status",status); }
        if(priority!=null) { where+=" AND priority=:priority"; args.put("priority",priority); }
        if(from!=null) { where+=" AND end_date>=:fromDay"; args.put("fromDay",from); }
        if(to!=null) { where+=" AND start_date<=:toDay"; args.put("toDay",to); }
        if(overdue) where+=" AND status<>'DONE' AND end_date<:today";
        if(soon) {
            where+=" AND status<>'DONE' AND end_date BETWEEN :today AND :weekEnd";
            args.put("weekEnd",LocalDate.now(ZONE).plusDays(6));
        }
        if(!q.isBlank()) {
            where+=" AND (LOWER(title) LIKE LOWER(:text) ESCAPE '!' OR LOWER(description) LIKE LOWER(:text) ESCAPE '!')";
            args.put("text","%"+q.strip().replace("!","!!").replace("%","!%").replace("_","!_")+"%");
        }
        var rows=db.queryForList(Register.tasks.read+where+" ORDER BY id LIMIT :size",args);
        var result=new LinkedHashMap<String,Object>();
        boolean more=rows.size()>limit;
        if(more) rows.remove(limit);
        result.put("items",rows);
        result.put("next",more?rows.getLast().get("id"):null);
        return result;
    }

    List<Map<String,Object>> weekTasks(LocalDate monday) {
        var args=params();
        args.put("start",monday);
        args.put("end",monday.plusDays(6));
        return db.queryForList("""
            SELECT person_id AS "personId",project_id AS "projectId",hours AS "hours",
                start_date AS "start",end_date AS "end"
            FROM tasks WHERE end_date>=:start AND start_date<=:end AND
            """+projects("project_id"),args);
    }
}
