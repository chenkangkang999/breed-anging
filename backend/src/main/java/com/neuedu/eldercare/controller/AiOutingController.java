package com.neuedu.eldercare.controller;

import com.neuedu.eldercare.service.AccountService;
import com.neuedu.eldercare.service.OutingRiskService;

import org.springframework.web.bind.annotation.*;

/**
 * AI 外出风控接口：查询/重算外出申请的风险评分与 AI 建议。
 * 任何登录用户可用（风险提示是安全辅助信息，非管理操作）。
 */
@RestController
@RequestMapping("/api/ai/outings")
public class AiOutingController {

    private final AccountService accounts;
    private final OutingRiskService risks;

    public AiOutingController(AccountService accounts, OutingRiskService risks) {
        this.accounts = accounts;
        this.risks = risks;
    }

    /** 查询风险评审结果（未评审则自动计算并落库）。 */
    @GetMapping("/{id}/risk")
    Object risk(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        accounts.current(auth);
        return risks.riskFor(id);
    }

    /** 重新计算风险评审结果。 */
    @PostMapping("/{id}/assess")
    Object reassess(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        accounts.current(auth);
        return risks.reassess(id);
    }
}
