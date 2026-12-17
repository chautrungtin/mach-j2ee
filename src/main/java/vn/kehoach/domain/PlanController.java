package vn.kehoach.domain;

import java.util.Map;
import org.springframework.dao.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/plans/{project}")
class PlanController {
    private final PlanService plans;
    PlanController(PlanService plans) { this.plans=plans; }

    record Baseline(String label) {}
    @GetMapping
    Map<String,Object> plan(@PathVariable long project,@RequestParam(required=false) Long baseline) {
        return plans.plan(project,baseline);
    }

    @PostMapping("/baseline")
    @ResponseStatus(HttpStatus.CREATED)
    void baseline(@PathVariable long project,@RequestBody Baseline form) {
        plans.capture(project,form.label);
    }

    @PostMapping("/links")
    @ResponseStatus(HttpStatus.CREATED)
    void link(@PathVariable long project,@RequestBody CriticalPath.Link link) {
        plans.link(project,link,false);
    }

    @DeleteMapping("/links")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable long project,@RequestParam long predecessor,@RequestParam long successor,
                @RequestParam int lag) {
        plans.link(project,new CriticalPath.Link(predecessor,successor,lag),true);
    }
    @ExceptionHandler(PortfolioService.Rule.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> rule(PortfolioService.Rule e) { return Map.of("message",e.getMessage()); }
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid() { return Map.of("message","Kiểm tra công việc, tên kế hoạch và số ngày chờ."); }
    @ExceptionHandler(EmptyResultDataAccessException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Map<String,String> missing() { return Map.of("message","Dự án không tồn tại."); }
    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> duplicate() { return Map.of("message","Liên kết hoặc tên đợt đã tồn tại, hoặc dữ liệu đã thay đổi."); }
}
