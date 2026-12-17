package vn.kehoach.domain;

import java.util.Map;
import jakarta.validation.Valid;
import org.springframework.dao.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/charter/{projectId}")
class CharterController {
    private final CharterService service;
    CharterController(CharterService service) { this.service=service; }

    @GetMapping
    CharterService.View load(@PathVariable long projectId) {
        return service.load(projectId);
    }

    @PutMapping
    CharterService.View save(@PathVariable long projectId,@RequestBody @Valid CharterService.Charter form) {
        return service.save(projectId,form);
    }

    @ExceptionHandler(CharterService.Rule.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid(CharterService.Rule e) { return Map.of("message",e.getMessage()); }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalidForm() {
        return Map.of("message","Kiểm tra các trường bắt buộc, công việc và người phụ trách của từng gói.");
    }

    @ExceptionHandler({CharterService.Stale.class,DataIntegrityViolationException.class,PessimisticLockingFailureException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> stale() {
        return Map.of("message","Dữ liệu đã thay đổi. Hãy sao chép nội dung cần giữ và tải lại điều lệ.");
    }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Map<String,String> missing() { return Map.of("message","Không tìm thấy dự án."); }
}
