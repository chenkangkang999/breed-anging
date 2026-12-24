package com.neuedu.eldercare.care.controller;

import com.neuedu.eldercare.care.service.AccountService;
import com.neuedu.eldercare.care.service.CatalogService;
import com.neuedu.eldercare.care.service.MutationAudit;

import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Function;

/**
 * 护理基础资料接口：护理项目与护理级别的增删改，仅管理员可用。
 */
@RestController
@RequestMapping("/api")
public class CatalogController {

    private final AccountService accounts;
    private final CatalogService catalog;
    private final MutationAudit audit;

    public CatalogController(AccountService accounts, CatalogService catalog, MutationAudit audit) {
        this.accounts = accounts;
        this.catalog = catalog;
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

    // ---------- 护理项目 ----------

    /** 新增护理项目。 */
    @PostMapping("/care-items")
    Object createCareItem(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "care-items", user -> catalog.createCareItem(user, body));
    }

    /** 修改护理项目。 */
    @PutMapping("/care-items/{id}")
    Object updateCareItem(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "UPDATE", "care-items", user -> catalog.updateCareItem(user, id, body));
    }

    /** 删除护理项目。 */
    @DeleteMapping("/care-items/{id}")
    Object deleteCareItem(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "care-items", user -> catalog.deleteCareItem(user, id));
    }

    // ---------- 护理级别 ----------

    /** 新增护理级别。 */
    @PostMapping("/care-levels")
    Object createLevel(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "care-levels", user -> catalog.createLevel(user, body));
    }

    /** 修改护理级别。 */
    @PutMapping("/care-levels/{id}")
    Object updateLevel(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "UPDATE", "care-levels", user -> catalog.updateLevel(user, id, body));
    }

    /** 删除护理级别。 */
    @DeleteMapping("/care-levels/{id}")
    Object deleteLevel(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "care-levels", user -> catalog.deleteLevel(user, id));
    }
}
