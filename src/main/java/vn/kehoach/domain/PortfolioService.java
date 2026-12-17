package vn.kehoach.domain;

import java.time.*;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.beans.DirectFieldAccessor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.validation.Validator;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.kehoach.AccessScope;

@Service
@Transactional
class PortfolioService {
    private final PortfolioRepository repo;
    private final ObjectMapper mapper;
    private final Validator validator;
    private final AccessScope access;
    private final ApprovalPolicy approvals;

    PortfolioService(PortfolioRepository repo,ObjectMapper mapper,Validator validator,AccessScope access,ApprovalPolicy approvals) {
        this.approvals=approvals;
        this.repo=repo;
        this.mapper=mapper.copy().disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        this.validator=validator;
        this.access=access;
    }

    Map<String,Object> seed(Register register,ObjectNode body) {
        if(register==Register.costs) body.put("status","APPROVED");
        return write(register,null,body,"Ban dự án",true);
    }

    public Map<String,Object> save(Register register,Long id,ObjectNode body,String actor) {
        return write(register,id,body,actor,false);
    }

    private Map<String,Object> write(Register register,Long id,ObjectNode body,String actor,boolean seed) {
        boolean creating=id==null;
        boolean restricted=!seed && !access.admin();
        if(restricted && (creating || register!=Register.tasks || !access.member())) deny();
        var version=body.remove("version");
        var suppliedId=body.remove("id");
        if(!creating && (version==null || !version.isIntegralNumber() || !version.canConvertToLong()
            || version.longValue()<0)) throw new IllegalArgumentException();
        if(!creating && suppliedId!=null && (!suppliedId.isIntegralNumber() ||
            !suppliedId.canConvertToLong() || suppliedId.longValue()!=id)) throw new IllegalArgumentException();
        if(register==Register.costs && creating && !seed) body.put("status","PENDING");
        Object row=mapper.convertValue(body,register.type);
        if(!validator.validate(row).isEmpty()) throw new IllegalArgumentException();
        var bean=new DirectFieldAccessor(row);
        var fields=new LinkedHashMap<String,Object>();
        for(String key:register.keys) {
            Object value=bean.getPropertyValue(key);
            fields.put(key,value==null?"":value instanceof String s?s.strip():value);
        }
        // All edits capable of changing a closed period synchronize with the close operation.
        LocalDate closed=period(register);
        Map<String,Object> before=creating?Map.of():repo.find(register,id,false);
        if(restricted && (!access.canEditTask(number(before,"projectId"),number(before,"personId"))
                || changedExcept(before,fields,"spent","status"))) deny();
        if(!creating && number(before,"version")!=version.longValue()) throw stale();
        if(row instanceof Entries.Cost cost) {
            checkDate(cost.date(),closed);
            if(!creating) {
                checkDate(day(before,"date"),closed);
                if("PENDING".equals(before.get("status")) && !"PENDING".equals(cost.status()))
                    approvals.costReviewer(id,actor);
                if((!"PENDING".equals(before.get("status")) || !"PENDING".equals(cost.status()))
                    && changedExcept(before,fields,"status"))
                    throw new Rule("Đưa khoản chi về chờ duyệt trước khi sửa nội dung.");
                if(!"PENDING".equals(before.get("status")) && !"PENDING".equals(cost.status())
                    && !cost.status().equals(before.get("status")))
                    throw new Rule("Cần đưa khoản chi về chờ duyệt để xét lại.");
            }
        }
        if(row instanceof Entries.Task task) {
            if(creating || changedExcept(before,fields,"spent","status","priority","title","description")) {
                checkDate(task.start(),closed);
                if(!creating) checkDate(day(before,"start"),closed);
            }
            var project=repo.find(Register.projects,task.projectId(),true);
            if(task.start().isAfter(task.end()) || task.start().isBefore(day(project,"start")) ||
                    task.end().isAfter(day(project,"end"))) throw new BadSchedule();
        } else if(row instanceof Entries.Project project) {
            if(project.start().isAfter(project.end())) throw new BadSchedule();
            if(!creating) {
                repo.find(Register.projects,id,true);
                if(repo.hasOutsideTasks(id,project.start(),project.end())) throw new BadSchedule();
            }
        }
        if(creating) id=repo.create(register,fields);
        else {
            fields.put("id",id);
            fields.put("version",version.longValue());
            if(!repo.replace(register,fields)) throw stale();
        }
        if(register==Register.costs && (creating || changedExcept(before,fields,"id","version","status")))
            approvals.recordCost(id,actor);
        var saved=repo.find(register,id,false);
        repo.audit(actor,action(creating?"Thêm":"Cập nhật",register,saved),register.name(),id,before,saved);
        return saved;
    }

    private static boolean changedExcept(Map<String,Object> before,Map<String,Object> fields,String... allowed) {
        var mutable=Set.of(allowed);
        for(var entry:fields.entrySet()) {
            if(mutable.contains(entry.getKey())) continue;
            Object old=before.get(entry.getKey()), value=entry.getValue();
            if(old instanceof Number && value instanceof Number) {
                if(new BigDecimal(old.toString()).compareTo(new BigDecimal(value.toString()))!=0) return true;
            } else if(!Objects.equals(String.valueOf(old),String.valueOf(value))) return true;
        }
        return false;
    }

    private LocalDate period(Register register) {
        return switch(register) {
            case costs,people,tasks -> repo.ledger(true);
            default -> null;
        };
    }
    static void checkDate(LocalDate date,LocalDate closed) {
        if(closed!=null && !date.isAfter(closed)) throw new Rule("Kỳ này đã khóa đến "+YearMonth.from(closed)+".");
    }
    static long number(Map<String,Object> row,String key) { return ((Number)row.get(key)).longValue(); }
    static LocalDate day(Map<String,Object> row,String key) { return LocalDate.parse(row.get(key).toString()); }
    static void deny() { throw new AccessDeniedException("Không có quyền thay đổi bản ghi."); }
    static OptimisticLockingFailureException stale() { return new OptimisticLockingFailureException("version"); }
    private String action(String verb,Register r,Map<String,Object> row) {
        return verb+" "+r.label+" “"+row.getOrDefault("name",row.get("title"))+"”";
    }
    public void delete(Register register,long id,long version,String actor) {
        if(!access.admin()) deny();
        var closed=period(register);
        var row=repo.find(register,id,true);
        if(register==Register.tasks) checkDate(day(row,"start"),closed);
        if(register==Register.costs) {
            checkDate(day(row,"date"),closed);
            if("APPROVED".equals(row.get("status"))) throw new Rule("Hủy duyệt trước khi xóa khoản chi.");
        }
        if(!repo.delete(register,id,version)) throw stale();
        repo.audit(actor,action("Xóa",register,row),register.name(),id,row,Map.of());
    }

    static class BadSchedule extends RuntimeException {}
    static class Rule extends RuntimeException { Rule(String message){ super(message); } }
}
