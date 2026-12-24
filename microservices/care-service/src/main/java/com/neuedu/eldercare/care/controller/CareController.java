package com.neuedu.eldercare.care.controller;

import com.neuedu.eldercare.care.service.AccountService;
import com.neuedu.eldercare.care.service.CareRecordsQuery;
import com.neuedu.eldercare.care.service.CareService;
import com.neuedu.eldercare.care.service.MutationAudit;

import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Function;

/**
 * 护理管理接口：护理服务的购买 / 续费 / 移除，以及日常护理记录的
 * 录入、删除与分页查询。
 */
@RestController
@RequestMapping("/api")
public class CareController {

    private final AccountService accounts;
    private final CareService care;
    private final CareRecordsQuery careRecords;
    private final MutationAudit audit;

    public CareController(
            AccountService accounts,
            CareService care,
            CareRecordsQuery careRecords,
            MutationAudit audit) {
        this.accounts = accounts;
        this.care = care;
        this.careRecords = careRecords;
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

    /** 购买护理服务（单个）。 */
    @PostMapping("/services")
    Object purchase(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "PURCHASE", "services", user -> care.purchase(user, body, false));
    }

    /** 批量购买护理服务。 */
    @PostMapping("/services/batch")
    Object batch(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(
                auth, "PURCHASE_BATCH", "services", user -> care.purchase(user, body, true));
    }

    /** 续费护理服务。 */
    @PostMapping("/services/{id}/renew")
    Object renew(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "RENEW", "services", user -> care.renew(user, id, body));
    }

    /** 移除护理服务。 */
    @DeleteMapping("/services/{id}")
    Object removeService(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "services", user -> care.removeService(user, id));
    }

    /** 录入护理记录。 */
    @PostMapping("/care-records")
    Object care(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "care-records", user -> care.care(user, body));
    }

    /** 删除护理记录。 */
    @DeleteMapping("/care-records/{id}")
    Object removeCare(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "care-records", user -> care.removeCare(user, id));
    }

    /** 分页 / 关键词查询护理记录，支持导出全部。 */
    @GetMapping("/care-records")
    Object careRecords(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Long customerId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "8") int size,
            @RequestParam(defaultValue = "false") boolean export) {
        return careRecords.search(accounts.current(auth), q, customerId, page, size, export);
    }
}
