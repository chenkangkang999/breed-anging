package com.neuedu.eldercare.customer.controller;

import com.neuedu.eldercare.customer.service.AccountService;
import com.neuedu.eldercare.customer.service.CustomerService;
import com.neuedu.eldercare.customer.service.MutationAudit;

import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Function;

/**
 * 客户管理接口：入住登记（增删改）、调换床位、分配健康管家、调整护理级别
 * 与床位使用历史的编辑。
 */
@RestController
@RequestMapping("/api")
public class CustomerController {

    private final AccountService accounts;
    private final CustomerService customers;
    private final MutationAudit audit;

    public CustomerController(
            AccountService accounts, CustomerService customers, MutationAudit audit) {
        this.accounts = accounts;
        this.customers = customers;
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

    /** 新增入住客户。 */
    @PostMapping("/customers")
    Object create(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "customers", user -> customers.create(user, body));
    }

    /** 修改客户档案。 */
    @PutMapping("/customers/{id}")
    Object update(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "UPDATE", "customers", user -> customers.update(user, id, body));
    }

    /** 删除客户（级联删除关联记录并释放床位）。 */
    @DeleteMapping("/customers/{id}")
    Object delete(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "customers", user -> customers.delete(user, id));
    }

    /** 客户调换床位。 */
    @PostMapping("/customers/{id}/transfer")
    Object transfer(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "TRANSFER", "customers", user -> customers.transfer(user, id, body));
    }

    /** 为客户分配健康管家。 */
    @PostMapping("/customers/{id}/assign")
    Object assign(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "ASSIGN", "customers", user -> customers.assign(user, id, body));
    }

    /** 调整客户护理级别。 */
    @PostMapping("/customers/{id}/level")
    Object level(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "SET_LEVEL", "customers", user -> customers.setLevel(user, id, body));
    }

    /** 编辑床位历史记录。 */
    @PutMapping("/bed-history/{id}")
    Object history(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(
                auth, "UPDATE", "bed-history", user -> customers.history(user, id, body, false));
    }

    /** 删除床位历史记录。 */
    @DeleteMapping("/bed-history/{id}")
    Object removeHistory(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(
                auth, "DELETE", "bed-history", user -> customers.history(user, id, Map.of(), true));
    }
}
