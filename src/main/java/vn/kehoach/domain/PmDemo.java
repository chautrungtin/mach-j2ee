package vn.kehoach.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.boot.*;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import static vn.kehoach.domain.PmRecord.Type.*;
import static vn.kehoach.domain.PmRecord.State.*;

@Component
@Order(3)
@Profile("demo & !prod")
class PmDemo implements ApplicationRunner {
    private final JdbcTemplate db;
    private final PmRepository pm;
    private final PortfolioRepository portfolio;

    PmDemo(JdbcTemplate db,PmRepository pm,PortfolioRepository portfolio) {
        this.db=db;
        this.pm=pm;
        this.portfolio=portfolio;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        db.queryForObject("SELECT attempts FROM auth_limits WHERE subject_key='bootstrap' FOR UPDATE",Integer.class);
        if(Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM events WHERE entity_type='pm_records')",Boolean.class))) return;
        var projects=db.queryForList("SELECT id,start_date,end_date FROM projects WHERE code='CS' AND name='Cổng dịch vụ khách hàng'");
        if(projects.isEmpty()) return;
        var p=projects.getFirst();
        long project=((Number)p.get("id")).longValue();
        var tasks=db.queryForList("SELECT id,person_id FROM tasks WHERE project_id=? ORDER BY id LIMIT 8",project);
        if(tasks.size()<8) return;
        LocalDate start=LocalDate.parse(p.get("start_date").toString());
        LocalDate end=LocalDate.parse(p.get("end_date").toString());
        if(start.plusDays(55).isAfter(end)) return;
        long task=((Number)tasks.get(5).get("id")).longValue();
        long second=((Number)tasks.get(6).get("id")).longValue();
        String[][] examples={
            {"Nghiệm thu bản thử nghiệm","Trình diễn tra cứu hợp đồng và tiếp nhận yêu cầu hỗ trợ."},
            {"Đợt 3 · Kiểm thử và hiệu năng","Rút ngắn thời gian tra cứu, kiểm tra phân quyền."},
            {"Trùng mã hợp đồng cũ","Đội dữ liệu cần đối chiếu các mã trùng trước khi chuyển đổi."},
            {"Bổ sung lọc hợp đồng sắp hết hạn","Dự kiến thêm hai ngày lập trình và một ngày kiểm thử."},
            {"Trưởng bộ phận chăm sóc khách hàng","Duyệt quy trình hỗ trợ. Nhận báo cáo vào chiều thứ Sáu."},
            {"Rà soát kết quả kiểm thử","Thành phần gồm trưởng nhóm phát triển, kiểm thử và nghiệp vụ."},
            {"Giới hạn tra cứu theo chi nhánh","Trưởng bộ phận xác nhận nhân viên chỉ được tra cứu khách hàng của chi nhánh."},
            {"Thời gian tra cứu hợp đồng","Ít nhất 95% yêu cầu hoàn tất trong hai giây khi có 80 người cùng truy cập."},
            {"Đối chiếu dữ liệu trước khi chạy thử","Thống nhất biểu mẫu đối chiếu với phòng kế toán từ đầu kỳ."},
            {"Bộ tài liệu vận hành","Bàn giao quy trình tiếp nhận yêu cầu và hướng dẫn xử lý lỗi."},
            {"Báo cáo tuần 6","Hoàn thành phân quyền. Đội kiểm thử đang kiểm tra quy trình tiếp nhận."},
            {"Kiểm tra luồng hỗ trợ","Đã kiểm tra thao tác tạo phiếu và chuyển bộ phận."},
            {"Cần thêm trường hợp hợp đồng hết hạn","Kiểm tra thông báo khi khách hàng gửi yêu cầu sau ngày hết hạn."}
        };
        for(var type:PmRecord.Type.values()) {
            int i=type.ordinal();
            var info=examples[i];
            long person=((Number)tasks.get(type==TIME||type==COMMENT?5:i%8).get("person_id")).longValue();
            var state=type==TIME ? APPROVED : type.initial;
            var entry=new PmRecord(null,null,project,type,info[0],info[1],person,
                start.plusDays(type==SPRINT?34:36+i%4),type.deadline?start.plusDays(51+i%5):null,
                type==COMMENT||type==TIME?task:null,type==TIME?new BigDecimal("3.5"):null,state,
                type==TIME?"Đã đối chiếu biên bản kiểm thử.":"","Ban dự án",type==SPRINT?List.of(task,second):List.of());
            long id=pm.save(entry,null,"Ban dự án");
            portfolio.audit("Ban dự án","Ghi nhận "+type.label+" #"+id,"pm_records",id,Map.of(),
                Map.of("id",id,"projectId",project,"personId",person,"status",state,"start",entry.start()));
        }
    }
}
