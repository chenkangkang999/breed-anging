package com.neuedu.eldercare.platform.controller;

import com.neuedu.eldercare.platform.service.AccountService;
import com.neuedu.eldercare.platform.service.MutationAudit;

import org.springframework.web.bind.annotation.*;

/**
 * 操作审计接口：查询最近的写操作审计记录（仅管理员可用）。
 */
@RestController
@RequestMapping("/api")
public class AuditController {

    private final AccountService accounts;
    private final MutationAudit audit;

    public AuditController(AccountService accounts, MutationAudit audit) {
        this.accounts = accounts;
        this.audit = audit;
    }

    /** 查询最近操作审计（仅管理员）。 */
    @GetMapping("/audit")
    Object audit(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(defaultValue = "" + MutationAudit.DEFAULT_LIMIT) int limit) {
        return audit.recent(accounts.current(auth), limit);
    }
}
