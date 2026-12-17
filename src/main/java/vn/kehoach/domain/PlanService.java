package vn.kehoach.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import vn.kehoach.AccessScope;
import static vn.kehoach.domain.CriticalPath.*;
import static vn.kehoach.domain.PortfolioService.*;
import static java.time.temporal.ChronoUnit.DAYS;

@Service
@Transactional
class PlanService {
    private final AccessScope scope;
    private final PortfolioRepository repo;
    private final JdbcTemplate db;
    PlanService(AccessScope scope,PortfolioRepository repo,JdbcTemplate db) {
        this.scope=scope;
        this.repo=repo;
        this.db=db;
    }
    private List<Link> links(long project) {
        return db.query("SELECT predecessor,successor,lag_days FROM task_links WHERE project_id=? ORDER BY predecessor,successor",
            (rs,i)->new Link(rs.getLong(1),rs.getLong(2),rs.getInt(3)),project);
    }
    private List<Map<String,Object>> tasks(long project) {
        return db.queryForList("""
            SELECT id AS "id",title AS "title",start_date AS "start",end_date AS "end",
                hours AS "hours",spent AS "spent",status AS "status"
            FROM tasks WHERE project_id=? ORDER BY start_date,id
            """,project);
    }
    private Result compute(long project,List<Map<String,Object>> rows,List<Link> links) {
        return schedule(rows.stream().map(t->new Activity(number(t,"id"),day(t,"start"),day(t,"end"))).toList(),links);
    }
    public void link(long project,Link link,boolean remove) {
        if(!scope.admin()) deny();
        repo.find(Register.projects,project,true);
        long from=link.predecessor(),to=link.successor();
        var fields=Map.<String,Object>of("projectId",project,"predecessor",from,"successor",to,"lag",link.lag());
        if(remove) {
            if(db.update("DELETE FROM task_links WHERE project_id=? AND predecessor=? AND successor=? AND lag_days=?",
                    project,from,to,link.lag())!=1) throw stale();
        } else {
            if(from==to) throw new IllegalArgumentException();
            var proposed=links(project);
            proposed.add(link);
            compute(project,tasks(project),proposed);
            db.update("INSERT INTO task_links(project_id,predecessor,successor,lag_days) VALUES (?,?,?,?)",
                project,from,to,link.lag());
        }
        repo.audit(scope.username(),(remove?"Gỡ":"Thêm")+" phụ thuộc #"+from+" → #"+to,"task_links",project,
            remove?fields:Map.of(),remove?Map.of():fields);
    }

    public void capture(long project,String label) {
        if(!scope.admin()) deny();
        if(label==null || label.isBlank() || label.length()>100) throw new IllegalArgumentException();
        var p=repo.find(Register.projects,project,true);
        var keys=new GeneratedKeyHolder();
        db.update(c->{
            var ps=c.prepareStatement("""
                INSERT INTO baselines(project_id,label,actor,end_date,budget) VALUES (?,?,?,?,?)
                """,new String[]{"id"});
            ps.setLong(1,project);
            ps.setString(2,label.strip());
            ps.setString(3,scope.username());
            ps.setObject(4,day(p,"end"));
            ps.setLong(5,number(p,"budget"));
            return ps;
        },keys);
        long id=keys.getKey().longValue();
        int count=db.update("""
            INSERT INTO baseline_tasks(baseline_id,task_id,title,start_date,end_date,hours)
            SELECT ?,id,title,start_date,end_date,hours FROM tasks WHERE project_id=?
            """,id,project);
        if(count==0) throw new Rule("Thêm công việc trước khi chốt kế hoạch.");
        repo.audit(scope.username(),"Chốt kế hoạch “"+label.strip()+"”","baselines",id,Map.of(),
            Map.of("projectId",project,"budget",p.get("budget"),"end",p.get("end")));
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> plan(long project,Long baseline) {
        if(!scope.canSee(project)) deny();
        var p=repo.find(Register.projects,project,false);
        var jobs=tasks(project);
        var edges=links(project);
        Result cpm=compute(project,jobs,edges);
        var versions=db.queryForList("""
            SELECT id AS "id",label AS "label",created_at AS "created",end_date AS "end",budget AS "budget"
            FROM baselines WHERE project_id=? ORDER BY id DESC
            """,project);
        var result=new LinkedHashMap<String,Object>();
        result.put("name",p.get("name"));
        result.put("end",p.get("end"));
        result.put("versions",versions);
        result.put("finish",cpm.finish());
        result.put("links",edges);
        result.put("items",jobs);
        if(scope.admin()) result.put("budget",p.get("budget"));
        else versions.forEach(v -> v.remove("budget"));
        Map<Long,Map<String,Object>> original=new LinkedHashMap<>();
        if(!versions.isEmpty()) {
            long id=baseline==null?number(versions.getFirst(),"id"):baseline;
            if(versions.stream().noneMatch(b->number(b,"id")==id)) throw new IllegalArgumentException();
            result.put("selected",id);
            for(var old:db.queryForList("""
                SELECT task_id AS "id",title AS "title",start_date AS "start",end_date AS "end",hours AS "hours"
                FROM baseline_tasks WHERE baseline_id=? ORDER BY task_id
                """,id)) original.put(number(old,"id"),old);
        } else if(baseline!=null) throw new IllegalArgumentException();
        var blocked=new HashSet<Long>();
        var pending=new HashSet<Long>();
        for(var job:jobs) if(!"DONE".equals(job.get("status"))) pending.add(number(job,"id"));
        for(var edge:edges) if(pending.contains(edge.predecessor())) blocked.add(edge.successor());
        for(var job:jobs) {
            long id=number(job,"id");
            var w=cpm.windows().get(id);
            job.put("projection",w);
            job.put("blocked",blocked.contains(id));
            var old=original.remove(id);
            if(old!=null) {
                job.put("baseline",old);
                job.put("variance",DAYS.between(day(old,"end"),day(job,"end")));
                job.put("hoursDelta",((BigDecimal)job.get("hours")).subtract((BigDecimal)old.get("hours")));
            }
        }
        result.put("removed",original.values());
        return result;
    }
}
