package vn.kehoach;

import java.util.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class AccountController {
    private final AccountService service;
    private final AuthLimits limits;
    private final AccessScope scope;

    AccountController(AccountService service,AuthLimits limits,AccessScope scope) {
        this.service=service;
        this.limits=limits;
        this.scope=scope;
    }

    @GetMapping("/accounts")
    Collection<AccountService.View> accounts() {
        return service.accounts();
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void create(@Valid @RequestBody AccountService.Input input) {
        service.save(null,input);
    }

    @PutMapping("/accounts/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable String name,@Valid @RequestBody AccountService.Input input) {
        service.save(name,input);
    }

    @DeleteMapping("/accounts/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disable(@PathVariable String name,@RequestParam long version) {
        service.disable(name,version);
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void password(@Valid @RequestBody AccountService.Password input) {
        if (!limits.password(scope.username())) throw new TooMany();
        service.password(input);
    }

    @ExceptionHandler({IllegalArgumentException.class,org.springframework.web.bind.MethodArgumentNotValidException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid() {
        return Map.of("message","Kiểm tra thông tin tài khoản, quyền và mật khẩu. Mật khẩu mới cần ít nhất 12 ký tự, tối đa 72 byte.");
    }

    @ExceptionHandler({AccountService.Conflict.class,DataIntegrityViolationException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> conflict() {
        return Map.of("message","Dữ liệu đã thay đổi, trùng tài khoản hoặc nhân sự. Hãy kiểm tra lại.");
    }

    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    static class TooMany extends RuntimeException {}
}
