package vn.kehoach.domain;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.*;
import java.sql.SQLException;
import java.sql.ResultSet;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import vn.kehoach.AccessScope;

@Service
@Transactional
class GovernanceService {
    record Submission(
        @NotNull @Positive Long projectId,
        @NotBlank @Size(max=160) String title,
        @NotBlank @Size(max=2000) String purpose,
        @NotBlank @Size(max=160) String tool,
        @NotNull @Pattern(regexp="LOW|MEDIUM|HIGH") String risk,
        @NotNull @Pattern(regexp="PUBLIC|INTERNAL|RESTRICTED") String dataClass,
        @NotBlank @Size(max=160) String owner,
        @NotBlank @Size(max=2000) String criteria,
        @NotBlank @Size(max=2000) String evidence,
        @NotBlank @Size(max=2000) String reference) {}

    record Review(
        @NotNull JsonNode version,
        @NotNull @Pattern(regexp="APPROVED|REJECTED|SUSPENDED") String decision,
        @NotBlank @Size(max=2000) String note,
        @NotBlank @Size(max=2000) String evidence,
        @NotNull JsonNode criteriaMet,
        @NotNull JsonNode dataChecked,
        @NotNull JsonNode humanChecked) {}

    static class Conflict extends RuntimeException {
        Conflict(String message) { super(message); }
    }
    private final JdbcTemplate db;
    private final AccessScope scope;
    private final PortfolioRepository portfolio;

    GovernanceService(JdbcTemplate db,AccessScope scope,PortfolioRepository portfolio) {
        this.db=db;
        this.scope=scope;
        this.portfolio=portfolio;
    }

    private void requireAdmin() {
        if(!scope.admin()) throw new AccessDeniedException("Chỉ quản trị viên được truy cập.");
    }

    private static final String PROJECTION="""
        SELECT id AS "id", project_id AS "projectId", version AS "version", title AS "title",
               purpose AS "purpose", tool_name AS "tool", risk_level AS "risk", data_class AS "dataClass",
               owner_name AS "owner", criteria AS "criteria", evidence AS "evidence", reference_text AS "reference",
               created_by AS "createdBy", created_at AS "createdAt", status AS "status"
          FROM governance_submissions
        """;

    private Map<String,Object> event(ResultSet rs) throws SQLException {
        return Map.of("actor",rs.getString("actor"),"decision",rs.getString("decision"),
            "note",rs.getString("review_note"),"evidence",rs.getString("evidence"),
            "createdAt",rs.getTimestamp("created_at").toInstant(),"criteriaMet",rs.getBoolean("criteria_met"),
            "dataChecked",rs.getBoolean("data_checked"),"humanChecked",rs.getBoolean("human_checked"));
    }

    private List<Map<String,Object>> attach(List<Map<String,Object>> rows) {
        Map<Long,List<Map<String,Object>>> histories=new HashMap<>();
        for(var row:rows) {
            var history=new ArrayList<Map<String,Object>>();
            histories.put(((Number)row.get("id")).longValue(),history);
            Object time=row.get("createdAt");
            row.put("createdAt",time instanceof java.time.OffsetDateTime zoned
                ? zoned.toInstant() : ((java.sql.Timestamp)time).toInstant());
            row.put("history",history);
        }
        if(!rows.isEmpty()) {
            String slots=String.join(",",Collections.nCopies(histories.size(),"?"));
            db.query("SELECT * FROM governance_reviews WHERE submission_id IN ("+slots+
                    ") ORDER BY submission_id,revision",rs->{
                histories.get(rs.getLong("submission_id")).add(event(rs));
            },histories.keySet().toArray());
        }
        return rows;
    }

    record Page(List<Map<String,Object>> items, boolean hasMore, long matches, Map<String,Object> summary) {}

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Page list(long project,Long before,String q,String status,String risk) {
        requireAdmin();
        if((before!=null && before<=0) || q.length()>160 ||
            !Set.of("","LOW","MEDIUM","HIGH").contains(risk) ||
            !Set.of("","PENDING","APPROVED","REJECTED","SUSPENDED").contains(status))
            throw new IllegalArgumentException("Kiểm tra bộ lọc và mốc phân trang.");
        portfolio.find(Register.projects,project,false);
        var summary=db.queryForMap("""
            SELECT count(*) AS "total",
                   count(CASE WHEN status='PENDING' THEN 1 END) AS "pending",
                   count(CASE WHEN status='APPROVED' THEN 1 END) AS "approved",
                   count(CASE WHEN risk_level='HIGH' THEN 1 END) AS "high"
            FROM governance_submissions WHERE project_id=?
            """,project);
        String scope=" WHERE project_id=?";
        List<Object> args=new ArrayList<>();
        args.add(project);
        if(!status.isEmpty()) { scope+=" AND status=?"; args.add(status); }
        if(!risk.isEmpty()) { scope+=" AND risk_level=?"; args.add(risk); }
        if(!q.isEmpty()) {
            String pattern="%"+q.toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%";
            scope+=" AND (lower(title) LIKE ? ESCAPE '!' OR lower(tool_name) LIKE ? ESCAPE '!' OR lower(owner_name) LIKE ? ESCAPE '!')";
            args.addAll(List.of(pattern,pattern,pattern));
        }
        long matches=args.size()==1 ? ((Number)summary.get("total")).longValue() :
            db.queryForObject("SELECT count(*) FROM governance_submissions"+scope,Long.class,args.toArray());
        if(before!=null) { scope+=" AND id<?"; args.add(before); }
        var rows=db.queryForList(PROJECTION+scope+" ORDER BY id DESC LIMIT 51",args.toArray());
        return new Page(attach(rows.subList(0,Math.min(50,rows.size()))),rows.size()>50,matches,summary);
    }

    private Map<String,Object> saved(long id) {
        return attach(List.of(db.queryForMap(PROJECTION+" WHERE id=?",id))).getFirst();
    }

    public Map<String,Object> submit(Submission item) {
        requireAdmin();
        if("RESTRICTED".equals(item.dataClass()))
            throw new IllegalArgumentException("Không tiếp nhận đề xuất sử dụng dữ liệu hạn chế.");
        portfolio.find(Register.projects,item.projectId(),true);
        var keys=new GeneratedKeyHolder();
        String actor=scope.username();
        db.update(connection->{
            var ps=connection.prepareStatement("""
                INSERT INTO governance_submissions(project_id,title,purpose,tool_name,risk_level,
                    data_class,owner_name,criteria,evidence,reference_text,created_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,new String[]{"id"});
            ps.setLong(1,item.projectId());
            int index=2;
            for(String field:List.of(item.title(),item.purpose(),item.tool(),item.risk(),item.dataClass(),
                    item.owner(),item.criteria(),item.evidence(),item.reference(),actor))
                ps.setString(index++,field.strip());
            return ps;
        },keys);
        long id=Objects.requireNonNull(keys.getKey()).longValue();
        var result=saved(id);
        portfolio.audit(actor,"Gửi đề xuất #"+id,"governance",id,Map.of(),result);
        return result;
    }

    public Map<String,Object> review(long id,Review form) {
        requireAdmin();
        if(!form.version().isIntegralNumber() || !form.version().canConvertToLong() || form.version().longValue()<0 ||
            !form.criteriaMet().isBoolean() || !form.dataChecked().isBoolean() || !form.humanChecked().isBoolean())
            throw new IllegalArgumentException("Kiểm tra phiên bản và các xác nhận xét duyệt.");
        long version=form.version().longValue();
        String actor=scope.username();
        var previous=db.queryForMap(PROJECTION+" WHERE id=? FOR UPDATE",id);
        if(((Number)previous.get("version")).longValue()!=version)
            throw new Conflict("Đề xuất đã thay đổi. Hãy tải lại trước khi xét duyệt.");
        boolean suspend=form.decision().equals("SUSPENDED");
        if(!(suspend?"APPROVED":"PENDING").equals(previous.get("status")))
            throw new Conflict("Không thể chuyển trạng thái. Hãy lập đề xuất mới để điều chỉnh.");
        if(!suspend && actor.equals(previous.get("createdBy")))
            throw new AccessDeniedException("Người lập không tự xét duyệt đề xuất.");
        boolean criteria=form.criteriaMet().booleanValue(),data=form.dataChecked().booleanValue(),
            human=form.humanChecked().booleanValue();
        if(form.decision().equals("APPROVED") && !(criteria && data && human))
            throw new IllegalArgumentException("Cần xác nhận đủ ba điều kiện trước khi phê duyệt.");
        db.update("UPDATE governance_submissions SET status=?,version=version+1 WHERE id=?",form.decision(),id);
        db.update("""
            INSERT INTO governance_reviews(submission_id,revision,actor,decision,review_note,evidence,
                criteria_met,data_checked,human_checked) VALUES (?,?,?,?,?,?,?,?,?)
            """,id,version+1,actor,form.decision(),form.note().strip(),form.evidence().strip(),criteria,data,human);
        var result=saved(id);
        String verb=suspend?"Tạm dừng":form.decision().equals("APPROVED")?"Phê duyệt":"Từ chối";
        portfolio.audit(actor,verb+" đề xuất #"+id,"governance",id,previous,result);
        return result;
    }
}
