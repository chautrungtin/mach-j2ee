package vn.kehoach.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import vn.kehoach.AccessScope;
import vn.kehoach.domain.PmRecord.*;
import static vn.kehoach.domain.PmRecord.Type.*;
import static vn.kehoach.domain.PmRecord.State.*;

@Service
@Transactional
class PmService {
    private final PmRepository pm;
    private final PortfolioRepository portfolio;
    private final AccessScope scope;
    private final ApprovalPolicy approvals;

    PmService(PmRepository pm,PortfolioRepository portfolio,AccessScope scope,ApprovalPolicy approvals) {
        this.approvals=approvals;
        this.pm=pm;
        this.portfolio=portfolio;
        this.scope=scope;
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public PmRepository.Page search(long projectId,Type type,State status,String q,Long taskId,int page,int size) {
        check(projectId>0 && (taskId==null || taskId>0) && page>=0 && size>0 && size<=100 && q.length()<=160,
            "Kiểm tra mã dự án, công việc, từ khóa và kích thước trang (1–100).");
        allow(scope.canSee(projectId));
        portfolio.find(Register.projects,projectId,false);
        return pm.search(projectId,type,status,q,taskId,page,size);
    }

    public PmRecord save(Long id,PmRecord form) {
        allow(scope.canSee(form.projectId()));
        boolean member=!scope.admin();
        if(member) allow(id==null && scope.member() && Set.of(ISSUE,TIME,COMMENT).contains(form.type())
            && form.personId().equals(scope.personId()));
        if(id==null) {
            check(form.id()==null && form.version()==null,"Bản ghi mới không được có mã hoặc phiên bản.");
            check(form.author()==null || form.author().equals(scope.username()),"Không thay đổi người tạo.");
        } else check((form.id()==null || form.id().equals(id)) && form.version()!=null,"Kiểm tra mã và phiên bản.");

        // Ledger first, then project, record and sorted task IDs. All approvals on a given day
        // see the same ledger lock even if the person worked on two different projects.
        if(form.type()==TIME) openPeriod(form.start());
        var project=portfolio.find(Register.projects,form.projectId(),true);
        var old=id==null ? null : pm.find(id,true);
        if(old!=null) {
            mutable(old,form.version());
            check(old.type()==form.type() && old.projectId().equals(form.projectId()),"Không đổi loại hồ sơ hoặc dự án.");
            if(old.type()==TIME && !old.start().equals(form.start())) openPeriod(old.start());
            check(form.author()==null || old.author().equals(form.author()),"Không thay đổi người tạo.");
        }
        transition(form,old);
        validate(form,project,member,id);
        if(id!=null && old.status()==PENDING && form.status()!=PENDING)
            approvals.pmReviewer(id,scope.username());
        var result=pm.find(pm.save(form,id,scope.username()),false);
        if(form.status()==PENDING && (old==null || !old.sameContent(form)))
            approvals.recordPm(result.id(),scope.username());
        String verb=old==null ? "Tạo" : old.status()==form.status() ? "Cập nhật" : switch(form.status()) {
            case APPROVED -> "Duyệt";
            case REJECTED -> "Từ chối";
            default -> "Đóng";
        };
        audit(verb,old,result);
        return result;
    }

    private void transition(PmRecord form,PmRecord old) {
        State initial=form.type().initial;
        if(old==null || form.status()==initial) {
            check(form.status()==initial,"Trạng thái ban đầu không hợp lệ.");
            check(form.resolution().isBlank(),"Chỉ ghi kết quả khi kết thúc xử lý.");
            return;
        }
        check((initial==OPEN && form.status()==CLOSED)
            || (initial==PENDING && (form.status()==APPROVED || form.status()==REJECTED)),
            "Trạng thái mới không phù hợp với quy trình.");
        check(!form.resolution().isBlank(),"Cần ghi kết quả hoặc lý do trước khi kết thúc.");
        check(old.sameContent(form),"Hãy lưu thay đổi nội dung trước khi kết thúc xử lý.");
    }

    private void validate(PmRecord form,Map<String,Object> project,boolean member,Long id) {
        Type type=form.type();
        if(type.deadline) check(form.end()!=null,"Cần chọn ngày kết thúc.");
        if(form.end()!=null) check(!form.end().isBefore(form.start()),"Ngày kết thúc không được trước ngày bắt đầu.");
        if(type==SPRINT || type==MILESTONE)
            check(!form.start().isBefore(LocalDate.parse(project.get("start").toString()))
                && !form.end().isAfter(LocalDate.parse(project.get("end").toString())),
                "Mốc và đợt phát triển phải nằm trong thời gian dự án.");
        if(type==TIME || type==COMMENT) check(form.taskId()!=null,"Cần chọn công việc.");
        if(type==TIME) {
            check(form.hours()!=null && form.end()==null,"Ghi giờ cho một ngày, từ 0,01 đến 24 giờ.");
            if(form.status()==APPROVED)
                check(pm.approved(form.personId(),form.start()).add(form.hours()).compareTo(BigDecimal.valueOf(24))<=0,
                    "Tổng giờ đã duyệt của nhân sự trong ngày vượt quá 24 giờ.");
        } else check(form.hours()==null,"Chỉ phiếu ghi giờ có số giờ.");
        if(type==SPRINT) {
            check(form.taskId()==null && new HashSet<>(form.taskIds()).size()==form.taskIds().size(),
                "Chọn danh sách công việc không trùng lặp cho đợt phát triển.");
        } else check(form.taskIds().isEmpty(),"Chỉ đợt phát triển có danh sách công việc.");
        var tasks=form.taskId()==null ? form.taskIds() : List.of(form.taskId());
        if(tasks.isEmpty()) return;
        var assigned=pm.assigned(form.projectId(),tasks);
        check(assigned.size()==tasks.size(),"Công việc không thuộc dự án đã chọn.");
        if(member && type==TIME) allow(Objects.equals(assigned.get(form.taskId()),scope.personId()));
        if(type==SPRINT && form.status()==OPEN)
            check(!pm.hasActiveSprint(tasks,id==null?0:id),"Công việc đã có trong một đợt phát triển đang mở.");
    }

    public void delete(long id,long version) {
        allow(scope.admin());
        var entry=pm.find(id,false);
        if(entry.type()==TIME) openPeriod(entry.start());
        portfolio.find(Register.projects,entry.projectId(),true);
        entry=pm.find(id,true);
        mutable(entry,version);
        pm.delete(id);
        audit("Xóa",entry,null);
    }

    private void openPeriod(LocalDate day) {
        var through=portfolio.ledger(true);
        if(through!=null && !day.isAfter(through)) throw new Conflict("Ngày ghi giờ thuộc kỳ đã khóa.");
    }

    private void mutable(PmRecord entry,long version) {
        if(entry.version()!=version) throw new Conflict("Hồ sơ đã thay đổi. Vui lòng tải lại.");
        if(!entry.editable()) throw new Conflict("Hồ sơ đã kết thúc hoặc đã ghi sổ.");
    }

    private void audit(String verb,PmRecord before,PmRecord after) {
        var row=after==null?before:after;
        portfolio.audit(scope.username(),verb+" "+row.type().label+" #"+row.id(),"pm_records",row.id(),
            auditData(before),auditData(after));
    }

    private Map<String,Object> auditData(PmRecord row) {
        if(row==null) return Map.of();
        var fields=new HashMap<String,Object>();
        fields.put("id",row.id());
        fields.put("version",row.version());
        fields.put("projectId",row.projectId());
        fields.put("personId",row.personId());
        fields.put("start",row.start());
        fields.put("end",row.end());
        fields.put("status",row.status());
        fields.put("hours",row.hours());
        return fields;
    }

    private static void check(boolean condition,String message) {
        if(!condition) throw new Invalid(message);
    }
    private static void allow(boolean condition) {
        if(!condition) throw new AccessDeniedException("Không đủ quyền thao tác.");
    }

    static class Invalid extends RuntimeException { Invalid(String message) { super(message); } }
    static class Conflict extends RuntimeException { Conflict(String message) { super(message); } }
}
