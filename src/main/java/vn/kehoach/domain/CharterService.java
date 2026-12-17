package vn.kehoach.domain;

import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import vn.kehoach.AccessScope;

@Service
@Transactional
class CharterService {
    record WorkPackage(
        @NotBlank @Size(max=160) String title,
        @NotEmpty @Size(max=500) List<@NotNull @Positive Long> taskIds,
        @NotNull @Positive Long responsible,
        @NotNull @Positive Long accountable,
        @NotNull @Size(max=100) List<@NotNull @Positive Long> consulted,
        @NotNull @Size(max=100) List<@NotNull @Positive Long> informed
    ) {}
    record Charter(
        @NotNull @PositiveOrZero Long version,
        @NotBlank @Size(max=1600) String purpose,
        @NotBlank @Size(max=2400) String inScope,
        @NotBlank @Size(max=2400) String outScope,
        @NotBlank @Size(max=2400) String successCriteria,
        @NotBlank @Size(max=160) String sponsor,
        @NotNull @Size(max=100) List<@NotNull @Valid WorkPackage> packages
    ) {}
    record View(Charter charter,List<Map<String,Object>> tasks,Map<Long,String> names,long total) {}

    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate named;
    private final PortfolioRepository portfolio;
    private final AccessScope scope;

    CharterService(JdbcTemplate db,NamedParameterJdbcTemplate named,PortfolioRepository portfolio,AccessScope scope) {
        this.db=db;
        this.named=named;
        this.portfolio=portfolio;
        this.scope=scope;
    }

    private static class PackageRows {
        final String name;
        final List<Long> tasks=new ArrayList<>(),consulted=new ArrayList<>(),informed=new ArrayList<>();
        Long responsible,accountable;
        PackageRows(String name) { this.name=name; }
        WorkPackage convert() {
            return new WorkPackage(name,tasks,responsible,accountable,consulted,informed);
        }
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public View load(long project) {
        if(!scope.canSee(project)) throw new AccessDeniedException("Bạn chưa được phân công dự án này.");
        portfolio.find(Register.projects,project,false);
        return view(project);
    }

    private View view(long project) {
        var groups=new LinkedHashMap<Integer,PackageRows>();
        Map<Long,String> names=new LinkedHashMap<>();
        db.query("SELECT package_no,title FROM work_packages WHERE project_id=? ORDER BY package_no",
            rs->{ groups.put(rs.getInt(1),new PackageRows(rs.getString(2))); },project);
        db.query("""
            SELECT r.package_no,r.duty,r.person_id,p.name FROM package_roles r
            JOIN people p ON p.id=r.person_id WHERE r.project_id=? ORDER BY r.package_no,r.person_id
            """,rs->{
                var group=groups.get(rs.getInt(1));
                long id=rs.getLong(3);
                names.put(id,rs.getString(4));
                switch(rs.getString(2)) {
                    case "R" -> group.responsible=id;
                    case "A" -> group.accountable=id;
                    case "C" -> group.consulted.add(id);
                    case "I" -> group.informed.add(id);
                }
            },project);
        var tasks=db.queryForList("""
            SELECT m.package_no AS "packageNo",t.id AS "id",t.title AS "title",t.status AS "status",t.hours AS "hours"
              FROM package_tasks m JOIN tasks t ON t.id=m.task_id AND t.project_id=m.project_id
             WHERE m.project_id=? ORDER BY m.package_no,t.id
            """,project);
        tasks.forEach(t->groups.get(((Number)t.get("packageNo")).intValue()).tasks.add(((Number)t.get("id")).longValue()));
        var packages=groups.values().stream().map(PackageRows::convert).toList();
        var records=db.query("SELECT * FROM charters WHERE project_id=?",(rs,i)->new Charter(
            rs.getLong("version"),rs.getString("purpose"),rs.getString("in_scope"),rs.getString("out_scope"),
            rs.getString("success_criteria"),rs.getString("sponsor"),packages),project);
        var charter=records.isEmpty()?new Charter(0L,"","","","","",List.of()):records.getFirst();
        return new View(charter,tasks,names,db.queryForObject("SELECT COUNT(*) FROM tasks WHERE project_id=?",Long.class,project));
    }

    public View save(long project,Charter form) {
        if(!scope.admin()) throw new AccessDeniedException("Chỉ quản trị viên được sửa điều lệ.");
        portfolio.find(Register.projects,project,true);
        return store(project,form,scope.username());
    }

    // Caller already holds the project lock. The version governs the entire work breakdown and all RACI rows.
    View store(long project,Charter form,String actor) {
        long version=db.queryForObject("SELECT coalesce(max(version),0) FROM charters WHERE project_id=?",Long.class,project);
        if(version!=form.version()) throw new Stale();
        var taskRows=new ArrayList<Object[]>();
        var roleRows=new ArrayList<Object[]>();
        var groupRows=new ArrayList<Object[]>();
        Set<String> titles=new HashSet<>();
        Set<Long> tasks=new TreeSet<>(), people=new TreeSet<>();
        int seq=0;
        for(var group:form.packages()) {
            seq++;
            if(!titles.add(group.title().strip().toLowerCase(Locale.ROOT)))
                throw new Rule("Tên gói công việc phải khác nhau.");
            groupRows.add(new Object[]{project,seq,group.title().strip()});
            for(long task:group.taskIds()) {
                if(!tasks.add(task)) throw new Rule("Mỗi công việc chỉ thuộc một gói.");
                taskRows.add(new Object[]{project,seq,task});
            }
            Set<Long> assigned=new HashSet<>();
            var byRole=Map.of("R",List.of(group.responsible()),"A",List.of(group.accountable()),
                "C",group.consulted(),"I",group.informed());
            for(var role:byRole.entrySet()) for(long person:role.getValue()) {
                if(!assigned.add(person)) throw new Rule("Một người chỉ nhận một vai trò trong cùng gói.");
                roleRows.add(new Object[]{project,seq,person,role.getKey()});
                people.add(person);
            }
        }
        if(tasks.size()>5000) throw new Rule("Một điều lệ chứa tối đa 5.000 công việc.");
        if(!tasks.isEmpty() && named.queryForObject(
            "SELECT COUNT(*) FROM tasks WHERE project_id=:project AND id IN (:ids)",
            Map.of("project",project,"ids",tasks),Integer.class)!=tasks.size())
            throw new Rule("Có công việc không thuộc dự án này.");
        if(!people.isEmpty() && named.queryForObject(
            "SELECT COUNT(*) FROM people WHERE id IN (:ids)",Map.of("ids",people),Integer.class)!=people.size())
            throw new Rule("Nhân sự không còn trong danh sách.");
        Object[] fields={form.purpose().strip(),form.inScope().strip(),form.outScope().strip(),
            form.successCriteria().strip(),form.sponsor().strip(),project};
        if(version==0) db.update("""
            INSERT INTO charters(purpose,in_scope,out_scope,success_criteria,sponsor,project_id,version)
            VALUES (?,?,?,?,?,?,1)
            """,fields);
        else {
            db.update("""
                UPDATE charters SET purpose=?,in_scope=?,out_scope=?,success_criteria=?,sponsor=?,version=version+1
                WHERE project_id=?
                """,fields);
            db.update("DELETE FROM work_packages WHERE project_id=?",project);
        }
        if(!groupRows.isEmpty()) {
            db.batchUpdate("INSERT INTO work_packages(project_id,package_no,title) VALUES (?,?,?)",groupRows);
            db.batchUpdate("INSERT INTO package_tasks(project_id,package_no,task_id) VALUES (?,?,?)",taskRows);
            db.batchUpdate("INSERT INTO package_roles(project_id,package_no,person_id,duty) VALUES (?,?,?,?)",roleRows);
        }
        portfolio.audit(actor,"Lưu điều lệ dự án #"+project+" · "+seq+" gói công việc","charters",project,
            Map.of("projectId",project,"version",version),Map.of("projectId",project,"version",version+1));
        return view(project);
    }

    static class Rule extends RuntimeException { Rule(String message) { super(message); } }
    static class Stale extends RuntimeException {}
}
