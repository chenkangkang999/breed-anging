package com.neuedu.eldercare.platform.controller;

import static com.neuedu.eldercare.platform.dao.Database.map;

import com.neuedu.eldercare.platform.service.AccountService;
import com.neuedu.eldercare.platform.service.OverviewService;

import org.springframework.web.bind.annotation.*;

/**
 * 系统概览接口：健康检查与工作台状态快照。
 */
@RestController
@RequestMapping("/api")
public class OverviewController {

    private final AccountService accounts;
    private final OverviewService overview;

    public OverviewController(AccountService accounts, OverviewService overview) {
        this.accounts = accounts;
        this.overview = overview;
    }

    /** 健康检查接口，返回 {"status":"ok"}。 */
    @GetMapping("/health")
    Object health() {
        return map("status", "ok");
    }

    /** 查询业务状态快照。 */
    @GetMapping("/state")
    Object state(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(defaultValue = "true") boolean includeCareRecords) {
        return overview.state(accounts.current(auth), includeCareRecords);
    }
}
