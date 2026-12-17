package vn.kehoach.domain;

import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.dao.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import vn.kehoach.domain.PmRecord.*;

@RestController
@RequestMapping("/api/pm")
class PmController {
    private final PmService service;

    PmController(PmService service) { this.service=service; }

    @GetMapping
    PmRepository.Page search(@RequestParam long projectId,@RequestParam(required=false) Type type,
            @RequestParam(required=false) State status,@RequestParam(defaultValue="") String q,
            @RequestParam(required=false) Long taskId,@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size) {
        return service.search(projectId,type,status,q,taskId,page,size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PmRecord create(@Valid @RequestBody PmRecord form) {
        return service.save(null,form);
    }

    @PutMapping("/{id}")
    PmRecord update(@PathVariable long id,@Valid @RequestBody PmRecord form) {
        return service.save(id,form);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id,@RequestParam long version) {
        service.delete(id,version);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> badInput() {
        return Map.of("message","Kiểm tra loại hồ sơ, tiêu đề, người phụ trách, ngày và các giá trị đã nhập.");
    }

    @ExceptionHandler(PmService.Invalid.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid(PmService.Invalid e) { return Map.of("message",e.getMessage()); }

    @ExceptionHandler(PmService.Conflict.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> stale(PmService.Conflict e) { return Map.of("message",e.getMessage()); }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Map<String,String> missing() { return Map.of("message","Không tìm thấy hồ sơ hoặc dự án."); }

    @ExceptionHandler({DataIntegrityViolationException.class,PessimisticLockingFailureException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> conflict() { return Map.of("message","Liên kết không hợp lệ hoặc có cập nhật đồng thời."); }
}
