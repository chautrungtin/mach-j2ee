package vn.kehoach.domain;

import java.util.*;
import org.springframework.boot.*;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.kehoach.domain.CharterService.*;

@Component
@Profile("demo & !prod")
@Order(4)
class CharterDemo implements ApplicationRunner {
    private final JdbcTemplate db;
    private final CharterService service;
    CharterDemo(JdbcTemplate db,CharterService service) { this.db=db; this.service=service; }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        var projects=db.queryForList("""
            SELECT id FROM projects WHERE code='CS' AND name='Cổng dịch vụ khách hàng' FOR UPDATE
            """,Long.class);
        if(projects.isEmpty()) return;
        long project=projects.getFirst();
        if(db.queryForObject("SELECT COUNT(*) FROM charters WHERE project_id=?",Integer.class,project)>0) return;
        var tasks=db.queryForList("SELECT id FROM tasks WHERE project_id=? ORDER BY id LIMIT 8",Long.class,project);
        var team=db.queryForList("SELECT id FROM people ORDER BY id LIMIT 6",Long.class);
        if(tasks.size()!=8 || team.size()!=6) return;
        service.store(project,new Charter(0L,
            "Giúp nhân viên trả lời yêu cầu hỗ trợ ngay trong lần liên hệ đầu tiên.",
            "Tra cứu hợp đồng, phân quyền theo chi nhánh và chuyển phiếu hỗ trợ.",
            "Thanh toán trực tuyến và gia hạn hợp đồng tự động.",
            "95% lượt tra cứu hoàn thành trong hai giây. Không còn lỗi phân quyền khi nghiệm thu.",
            "Giám đốc dịch vụ khách hàng",List.of(
                new WorkPackage("Tra cứu hợp đồng",tasks.subList(0,4),team.get(3),team.get(0),List.of(team.get(2)),List.of(team.get(4))),
                new WorkPackage("Vận hành và nghiệm thu",tasks.subList(4,8),team.get(4),team.get(0),List.of(team.get(1)),List.of(team.get(5))))),
            "Ban dự án");
    }
}
