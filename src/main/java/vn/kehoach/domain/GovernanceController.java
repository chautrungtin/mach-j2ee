package vn.kehoach.domain;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.dao.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/governance")
class GovernanceController {
    private final GovernanceService service;
    GovernanceController(GovernanceService service) { this.service=service; }

    @GetMapping
    Object list(@RequestParam long projectId, @RequestParam(required=false) Long beforeId,
                @RequestParam(defaultValue="false") boolean paged, @RequestParam(defaultValue="") String q,
                @RequestParam(defaultValue="") String status,@RequestParam(defaultValue="") String risk) {
        var page=service.list(projectId,beforeId,q.strip(),status,risk);
        return paged ? page : page.items();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> submit(@Valid @RequestBody GovernanceService.Submission item) {
        return service.submit(item);
    }

    @PostMapping("/{id}/review")
    Map<String,Object> review(@PathVariable long id,@Valid @RequestBody GovernanceService.Review form) {
        return service.review(id,form);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid() {
        return Map.of("message","Kiểm tra trường bắt buộc, độ dài nội dung và định dạng dữ liệu.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> rule(IllegalArgumentException error) { return Map.of("message",error.getMessage()); }

    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    Map<String,String> forbidden(AccessDeniedException error) { return Map.of("message",error.getMessage()); }

    @ExceptionHandler(GovernanceService.Conflict.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> stale(GovernanceService.Conflict error) { return Map.of("message",error.getMessage()); }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Map<String,String> missing() { return Map.of("message","Không tìm thấy dự án hoặc đề xuất."); }
}
