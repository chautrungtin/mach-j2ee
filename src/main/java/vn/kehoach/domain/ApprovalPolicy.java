package vn.kehoach.domain;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Apply separation of duties in the deployed profile, even for administrators. */
@Component
class ApprovalPolicy {
    private final JdbcTemplate db;
    private final boolean enabled;

    ApprovalPolicy(JdbcTemplate db,@Value("${app.dual-approval:false}") boolean enabled) {
        this.db=db;
        this.enabled=enabled;
    }

    void costReviewer(long id,String actor) {
        if(enabled && db.queryForObject(
            "SELECT count(*) FROM costs WHERE id=? AND (created_by=? OR modified_by=?)",
            Long.class,id,actor,actor)>0)
            throw new PortfolioService.Rule("Cần một quản trị viên khác duyệt khoản chi do bạn lập hoặc chỉnh sửa.");
    }

    void recordCost(long id,String actor) {
        db.update("UPDATE costs SET created_by=coalesce(created_by,?),modified_by=? WHERE id=?",actor,actor,id);
    }

    void pmReviewer(long id,String actor) {
        if(enabled && db.queryForObject(
            "SELECT count(*) FROM pm_records WHERE id=? AND (author=? OR modified_by=?)",
            Long.class,id,actor,actor)>0)
            throw new PmService.Conflict("Cần một quản trị viên khác xét duyệt hồ sơ do bạn lập hoặc chỉnh sửa.");
    }

    void recordPm(long id,String actor) {
        db.update("UPDATE pm_records SET modified_by=? WHERE id=?",actor,id);
    }
}
