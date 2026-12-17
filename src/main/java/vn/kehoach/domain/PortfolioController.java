package vn.kehoach.domain;

import java.security.Principal;
import java.util.*;
import java.time.*;
import org.springframework.dao.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import com.fasterxml.jackson.databind.node.ObjectNode;

@RestController
@RequestMapping("/api")
class PortfolioController {
    private final PortfolioService service;

    private final PortfolioQueries queries;
    private final PlanningService planning;
    PortfolioController(PortfolioService service,PortfolioQueries queries,PlanningService planning) {
        this.queries=queries;
        this.planning=planning;
        this.service = service;
    }

    @GetMapping("/data")
    Map<String,Object> data() {
        return queries.snapshot();
    }

    @PostMapping("/{register}")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@PathVariable Register register, @RequestBody ObjectNode body, Principal user) {
        return service.save(register,null,body,user.getName());
    }

    @PutMapping("/{register}/{id}")
    Map<String,Object> replace(@PathVariable Register register, @PathVariable long id,
                               @RequestBody ObjectNode body, Principal user) {
        return service.save(register,id,body,user.getName());
    }

    @DeleteMapping("/{register}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Register register, @PathVariable long id, @RequestParam long version, Principal user) {
        service.delete(register,id,version,user.getName());
    }

    @ExceptionHandler({IllegalArgumentException.class,HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid() {
        return Map.of("message","Kiểm tra các trường bắt buộc, định dạng và giới hạn giá trị.");
    }

    @ExceptionHandler(PortfolioService.BadSchedule.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> schedule() {
        return Map.of("message","Ngày bắt đầu phải trước hoặc trùng ngày kết thúc. Lịch công việc phải nằm trong thời gian dự án.");
    }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Map<String,String> missing() {
        return Map.of("message","Không tìm thấy dữ liệu. Hãy tải lại trang.");
    }

    @ExceptionHandler({OptimisticLockingFailureException.class,PessimisticLockingFailureException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> stale() {
        return Map.of("message","Dữ liệu đã thay đổi. Hãy tải lại trang và kiểm tra trước khi lưu.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> conflict() {
        return Map.of("message","Mã dự án đã tồn tại hoặc có liên kết dữ liệu không hợp lệ. Kiểm tra các bản ghi liên quan.");
    }

    @GetMapping("/tasks-page")
    Map<String,Object> page(@RequestParam(required=false) Long projectId,
            @RequestParam(required=false) Long personId,@RequestParam(required=false) String status,
            @RequestParam(required=false) String priority,@RequestParam(required=false) LocalDate from,
            @RequestParam(required=false) LocalDate to,@RequestParam(defaultValue="") String q,
            @RequestParam(defaultValue="false") boolean overdue,@RequestParam(defaultValue="false") boolean dueWithinWeek,
            @RequestParam(defaultValue="0") long after,@RequestParam(defaultValue="50") int limit) {
        return queries.page(projectId,personId,status,priority,from,to,q,overdue,dueWithinWeek,after,limit);
    }

    @GetMapping("/workload")
    List<Map<String,Object>> workload(@RequestParam LocalDate start,@RequestParam(required=false) Long projectId) {
        return planning.workload(start,projectId);
    }

    record Holiday(Long personId,LocalDate date,String title) {}
    record Closing(YearMonth month) {}

    @PostMapping("/holidays")
    @ResponseStatus(HttpStatus.CREATED)
    void holiday(@RequestBody Holiday input) {
        planning.addHoliday(input.personId,input.date,input.title);
    }

    @DeleteMapping("/holidays/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable long id) { planning.removeHoliday(id); }

    @PostMapping("/lock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@RequestBody Closing input) { planning.close(input.month); }

    @ExceptionHandler(PortfolioService.Rule.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> locked(PortfolioService.Rule e) { return Map.of("message",e.getMessage()); }
}
