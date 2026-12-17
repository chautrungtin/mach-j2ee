package vn.kehoach.domain;

import java.time.LocalDate;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.web.server.ResponseStatusException;
import vn.kehoach.AccessScope;

/** Read-only steering report with one repeatable snapshot, scoped before any join. */
@RestController
@RequestMapping("/api/report")
class ReportController {
    private final JdbcTemplate db;
    private final AccessScope scope;
    private final PortfolioRepository portfolio;
    ReportController(JdbcTemplate db,AccessScope scope,PortfolioRepository portfolio) {
        this.db=db;
        this.scope=scope;
        this.portfolio=portfolio;
    }

    @GetMapping("/{id}")
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> report(@PathVariable long id,@RequestParam(required=false) LocalDate on) {
        if(!scope.canSee(id)) PortfolioService.deny();
        if(on==null) on=LocalDate.now(PortfolioQueries.ZONE);
        if(on.getYear()<1900 || on.getYear()>9998) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        Map<String,Object> project;
        try { project=portfolio.find(Register.projects,id,false); }
        catch(EmptyResultDataAccessException missing) { throw new ResponseStatusException(HttpStatus.NOT_FOUND); }
        var data=new LinkedHashMap<String,Object>();
        for(String key:List.of("name","code","start","end")) data.put(key,project.get(key));
        data.put("on",on);
        data.put("weekEnd",on.plusDays(6));
        var stats=db.queryForMap("""
            SELECT count(*) AS "all",count(CASE WHEN status='DONE' THEN 1 END) AS "done",
              count(CASE WHEN status<>'DONE' AND end_date<? THEN 1 END) AS "late",
              coalesce(sum(hours),0) AS "hours", coalesce(sum(spent),0) AS "spent"
            FROM tasks WHERE project_id=?
            """,on,id);
        data.put("hours",stats.remove("hours"));
        data.put("spent",stats.remove("spent"));
        data.put("counts",stats);
        if(scope.admin()) {
            data.put("budget",project.get("budget").toString());
            for(String status:List.of("APPROVED","PENDING")) {
                var total=db.queryForObject("SELECT coalesce(sum(amount),0) FROM costs WHERE project_id=? AND status=?",
                    BigDecimal.class,id,status);
                data.put(status.toLowerCase(Locale.ROOT),total.toPlainString());
            }
        }
        data.put("risks",db.queryForList("""
            SELECT r.title AS "title",r.impact*r.probability AS "score",p.name AS "person",r.response AS "response"
            FROM risks r JOIN people p ON r.person_id=p.id
            WHERE project_id=? AND status<>'CLOSED' ORDER BY r.impact*r.probability DESC,r.id LIMIT 10
            """,id));
        data.put("issues",records(id,"ISSUE","OPEN"));
        data.put("changes",records(id,"CHANGE","PENDING"));
        data.put("milestones",records(id,"MILESTONE","OPEN"));
        data.put("decisions",records(id,"DECISION","LOGGED"));
        String tasks="""
            SELECT t.title AS "title", t.end_date AS "end",p.name AS "person",t.status AS "status",t.priority AS "priority"
            FROM tasks t JOIN people p ON p.id=t.person_id WHERE project_id=? AND t.status<>'DONE' AND
            """;
        data.put("overdue",db.queryForList(tasks+" end_date<? ORDER BY end_date,t.id LIMIT 10",id,on));
        data.put("upcoming",db.queryForList(tasks+" end_date BETWEEN ? AND ? ORDER BY end_date,t.id LIMIT 10",id,on,on.plusDays(6)));
        data.put("people",db.queryForList("""
            SELECT p.name AS "name",sum(t.hours) AS "hours",sum(t.spent) AS "spent",
                count(CASE WHEN t.status='DONE' THEN 1 END) AS "done",count(*) AS "total"
            FROM tasks t JOIN people p ON t.person_id=p.id WHERE project_id=?
            GROUP BY p.id,p.name ORDER BY sum(t.hours) DESC,p.id
            """,id));
        return data;
    }
    private List<Map<String,Object>> records(long project,String type,String state) {
        String order="DECISION".equals(type)?"start_date DESC,r.id DESC":"end_date,r.id";
        return db.queryForList("""
            SELECT r.title AS "title",r.start_date AS "start",r.end_date AS "end",p.name AS "person",
              r.description AS "description",r.resolution AS "resolution",r.status AS "status"
            FROM pm_records r JOIN people p ON r.person_id=p.id WHERE project_id=? AND entry_type=? AND status=?
            ORDER BY
            """+order+" LIMIT 10",project,type,state);
    }
}
