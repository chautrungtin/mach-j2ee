package vn.kehoach.domain;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

record PmRecord(
    @Positive Long id, @PositiveOrZero Long version, @NotNull @Positive Long projectId,
    @NotNull Type type, @NotBlank @Size(max=240) String title, @Size(max=4000) String description,
    @NotNull @Positive Long personId, @NotNull LocalDate start, LocalDate end, @Positive Long taskId,
    @Digits(integer=2,fraction=2) @DecimalMin(value="0",inclusive=false) @Max(24) BigDecimal hours,
    @NotNull State status, @Size(max=2000) String resolution, @Size(max=40) String author,
    @Size(max=200) List<@Positive @NotNull Long> taskIds) {

    PmRecord {
        title=title==null ? "" : title.strip();
        description=description==null ? "" : description.strip();
        resolution=resolution==null ? "" : resolution.strip();
        taskIds=taskIds==null ? List.of() : taskIds;
        if(hours!=null) hours=hours.stripTrailingZeros();
    }

    enum State { OPEN,CLOSED,PENDING,APPROVED,REJECTED,LOGGED }

    enum Type {
        MILESTONE("mốc dự án",State.OPEN,true),
        SPRINT("đợt phát triển",State.OPEN,true),
        ISSUE("vướng mắc",State.OPEN,true),
        CHANGE("yêu cầu thay đổi",State.PENDING,true),
        STAKEHOLDER("bên liên quan",State.OPEN,false),
        MEETING("cuộc họp",State.OPEN,false),
        DECISION("quyết định",State.LOGGED,false),
        QUALITY("điểm kiểm soát chất lượng",State.PENDING,true),
        LESSON("bài học kinh nghiệm",State.OPEN,false),
        DELIVERABLE("sản phẩm bàn giao",State.PENDING,true),
        UPDATE("báo cáo tiến độ",State.LOGGED,false),
        TIME("phiếu ghi giờ",State.PENDING,false),
        COMMENT("bình luận",State.LOGGED,false);

        final String label;
        final State initial;
        final boolean deadline;

        Type(String label,State initial,boolean deadline) {
            this.label=label;
            this.initial=initial;
            this.deadline=deadline;
        }
    }

    boolean editable() {
        return status==State.OPEN || status==State.PENDING;
    }

    // Approval must cover the exact material submitted, including all assigned tasks.
    boolean sameContent(PmRecord other) {
        return title.equals(other.title) && description.equals(other.description)
            && personId.equals(other.personId) && start.equals(other.start) && Objects.equals(end,other.end)
            && Objects.equals(taskId,other.taskId) && Objects.equals(hours,other.hours)
            && new HashSet<>(taskIds).equals(new HashSet<>(other.taskIds));
    }
}
