package com.neuedu.eldercare.approval.controller;

import com.neuedu.eldercare.approval.service.AccountService;
import com.neuedu.eldercare.approval.service.ApprovalService;
import com.neuedu.eldercare.approval.service.MutationAudit;

import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Function;

/**
 * 申请审批接口：外出 / 退住申请的提交、审批、撤回与外出回院登记。
 */
@RestController
@RequestMapping("/api")
public class ApprovalController {

    private final AccountService accounts;
    private final ApprovalService approvals;
    private final MutationAudit audit;

    public ApprovalController(
            AccountService accounts, ApprovalService approvals, MutationAudit audit) {
        this.accounts = accounts;
        this.approvals = approvals;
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

    /** 提交外出申请。 */
    @PostMapping("/outings")
    Object outing(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "APPLY", "outings", user -> approvals.apply(user, "outings", body));
    }

    /** 提交退住申请。 */
    @PostMapping("/checkouts")
    Object checkout(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "APPLY", "checkouts", user -> approvals.apply(user, "checkouts", body));
    }

    /** 审批外出申请。 */
    @PostMapping("/outings/{id}/approve")
    Object approveOuting(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(
                auth, "REVIEW", "outings", user -> approvals.approve(user, "outings", id, body));
    }

    /** 审批退住申请。 */
    @PostMapping("/checkouts/{id}/approve")
    Object approveCheckout(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(
                auth, "REVIEW", "checkouts", user -> approvals.approve(user, "checkouts", id, body));
    }

    /** 撤回外出申请。 */
    @DeleteMapping("/outings/{id}")
    Object withdrawOuting(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "WITHDRAW", "outings", user -> approvals.withdraw(user, "outings", id));
    }

    /** 撤回退住申请。 */
    @DeleteMapping("/checkouts/{id}")
    Object withdrawCheckout(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(
                auth, "WITHDRAW", "checkouts", user -> approvals.withdraw(user, "checkouts", id));
    }

    /** 登记外出客户回院。 */
    @PostMapping("/outings/{id}/return")
    Object returnHome(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body) {
        return mutate(
                auth,
                "RETURN",
                "outings",
                user -> approvals.returnHome(user, id, body == null ? Map.of() : body));
    }
}
