package com.neuedu.eldercare.customer.controller;

import com.neuedu.eldercare.customer.service.AccountService;
import com.neuedu.eldercare.customer.service.MutationAudit;

import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Function;

/**
 * 用户管理接口：系统账号（管理员 / 健康管家）的增删改，仅管理员可用。
 */
@RestController
@RequestMapping("/api")
public class UserController {

    private final AccountService accounts;
    private final MutationAudit audit;

    public UserController(AccountService accounts, MutationAudit audit) {
        this.accounts = accounts;
        this.audit = audit;
    }

    /** 把写操作包装为带审计的事务执行。 */
    private Object mutate(
            String auth,
            String action,
            String resource,
            Function<Map<String, Object>, Object> operation) {
        return audit.write(() -> accounts.current(auth), action, resource, operation);
    }

    /** 新增用户账号。 */
    @PostMapping("/users")
    Object create(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "users", user -> accounts.createUser(user, body));
    }

    /** 修改用户账号。 */
    @PutMapping("/users/{id}")
    Object update(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "UPDATE", "users", user -> accounts.changeUser(user, id, body));
    }

    /** 删除用户账号。 */
    @DeleteMapping("/users/{id}")
    Object delete(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "users", user -> accounts.deleteUser(user, id));
    }
}
