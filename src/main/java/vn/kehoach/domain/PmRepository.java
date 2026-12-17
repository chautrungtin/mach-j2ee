package vn.kehoach.domain;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

import org.springframework.jdbc.core.namedparam.*;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import vn.kehoach.domain.PmRecord.*;

@Repository
class PmRepository {
    record Page(List<PmRecord> items,long total,int page,int size,Map<Long,String> taskTitles) {}

    private final NamedParameterJdbcTemplate db;

    PmRepository(NamedParameterJdbcTemplate db) { this.db=db; }

    private PmRecord row(ResultSet rs,int n) throws SQLException {
        return new PmRecord(rs.getLong("id"),rs.getLong("version"),rs.getLong("project_id"),
            Type.valueOf(rs.getString("entry_type")),rs.getString("title"),rs.getString("description"),
            rs.getLong("person_id"),rs.getObject("start_date",LocalDate.class),rs.getObject("end_date",LocalDate.class),
            rs.getObject("task_id",Long.class),rs.getBigDecimal("hours"),State.valueOf(rs.getString("status")),
            rs.getString("resolution"),rs.getString("author"),new ArrayList<>());
    }

    private void loadLinks(List<PmRecord> rows) {
        Map<Long,List<Long>> links=new HashMap<>();
        for (var row:rows) if(row.type()==Type.SPRINT) links.put(row.id(),row.taskIds());
        if(!links.isEmpty()) db.query("""
            SELECT record_id,task_id FROM pm_sprint_tasks WHERE record_id IN (:ids) ORDER BY record_id,task_id
            """,Map.of("ids",links.keySet()),rs -> {
                links.get(rs.getLong(1)).add(rs.getLong(2));
            });
    }

    Page search(long projectId,Type type,State status,String query,Long taskId,int page,int size) {
        var p=new MapSqlParameterSource("project",projectId);
        String where=" FROM pm_records r WHERE r.project_id=:project";
        if(type!=null) {
            where+=" AND r.entry_type=:kind";
            p.addValue("kind",type.name());
        }
        if(status!=null) {
            where+=" AND r.status=:state";
            p.addValue("state",status.name());
        }
        if(taskId!=null) {
            where+=" AND (r.task_id=:task OR EXISTS (SELECT 1 FROM pm_sprint_tasks s WHERE s.record_id=r.id AND s.task_id=:task))";
            p.addValue("task",taskId);
        }
        if(!query.isBlank()) {
            where+="""
                 AND (LOWER(r.title) LIKE LOWER(:term) ESCAPE '!' OR LOWER(r.description) LIKE LOWER(:term) ESCAPE '!'
                      OR LOWER(r.resolution) LIKE LOWER(:term) ESCAPE '!')
                """;
            p.addValue("term","%"+query.strip().replace("!","!!").replace("%","!%").replace("_","!_")+"%");
        }
        long total=Objects.requireNonNull(db.queryForObject("SELECT COUNT(*)"+where,p,Long.class));
        List<PmRecord> items=db.query("SELECT r.*"+where+" ORDER BY r.id DESC LIMIT :size OFFSET :offset",
            p.addValue("size",size).addValue("offset",(long)page*size),this::row);
        loadLinks(items);
        Set<Long> taskIds=new HashSet<>();
        for (var item:items) {
            if (item.taskId()!=null) taskIds.add(item.taskId());
            taskIds.addAll(item.taskIds());
        }
        Map<Long,String> titles=new HashMap<>();
        if(!taskIds.isEmpty()) db.query("SELECT id,title FROM tasks WHERE project_id=:project AND id IN (:ids)",
            Map.of("project",projectId,"ids",taskIds),rs -> { titles.put(rs.getLong(1),rs.getString(2)); });
        return new Page(items,total,page,size,titles);
    }

    PmRecord find(long id,boolean lock) {
        var row=db.queryForObject("SELECT * FROM pm_records WHERE id=:id"+(lock?" FOR UPDATE":""),
            Map.of("id",id),this::row);
        loadLinks(List.of(Objects.requireNonNull(row)));
        return row;
    }

    boolean hasActiveSprint(List<Long> tasks,long except) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM pm_sprint_tasks s JOIN pm_records p ON s.record_id=p.id
                WHERE s.task_id IN (:tasks) AND p.status='OPEN' AND p.id<>:except)
            """,Map.of("tasks",tasks,"except",except),Boolean.class));
    }

    Map<Long,Long> assigned(long projectId,Collection<Long> ids) {
        Map<Long,Long> tasks=new HashMap<>();
        db.query("SELECT id,person_id FROM tasks WHERE project_id=:project AND id IN (:ids) ORDER BY id FOR UPDATE",
            Map.of("project",projectId,"ids",ids),rs -> { tasks.put(rs.getLong(1),rs.getLong(2)); });
        return tasks;
    }

    BigDecimal approved(long personId,LocalDate start) {
        return db.queryForObject("""
            SELECT coalesce(sum(hours),0) FROM pm_records
            WHERE person_id=:person AND start_date=:start AND entry_type='TIME' AND status='APPROVED'
            """,Map.of("person",personId,"start",start),BigDecimal.class);
    }

    long save(PmRecord form,Long id,String actor) {
        var p=new MapSqlParameterSource()
            .addValue("project",form.projectId()).addValue("kind",form.type().name())
            .addValue("title",form.title()).addValue("description",form.description())
            .addValue("person",form.personId()).addValue("start",form.start()).addValue("end",form.end())
            .addValue("task",form.taskId()).addValue("hours",form.hours())
            .addValue("state",form.status().name()).addValue("resolution",form.resolution());
        if(id==null) {
            var key=new GeneratedKeyHolder();
            db.update("""
                INSERT INTO pm_records(project_id,entry_type,title,description,person_id,start_date,
                    end_date,task_id,hours,status,resolution,author)
                VALUES (:project,:kind,:title,:description,:person,:start,:end,:task,:hours,:state,:resolution,:actor)
                """,p.addValue("actor",actor),key,new String[]{"id"});
            id=Objects.requireNonNull(key.getKey()).longValue();
        } else {
            db.update("""
                UPDATE pm_records SET title=:title,description=:description,person_id=:person,start_date=:start,
                    end_date=:end,task_id=:task,hours=:hours,status=:state,resolution=:resolution,version=version+1
                WHERE id=:id
                """,p.addValue("id",id));
            if(form.type()==Type.SPRINT) db.update("DELETE FROM pm_sprint_tasks WHERE record_id=:id",p);
        }
        long saved=id;
        if(!form.taskIds().isEmpty()) db.batchUpdate("""
            INSERT INTO pm_sprint_tasks(record_id,project_id,task_id) VALUES(:record,:project,:task)
            """,form.taskIds().stream().map(task -> new MapSqlParameterSource("record",saved)
                .addValue("project",form.projectId()).addValue("task",task)).toArray(MapSqlParameterSource[]::new));
        return id;
    }

    void delete(long id) {
        db.update("DELETE FROM pm_records WHERE id=:id",Map.of("id",id));
    }
}
