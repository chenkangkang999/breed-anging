package com.neuedu.eldercare.controller;

import static com.neuedu.eldercare.dao.Database.number;
import static com.neuedu.eldercare.dao.Database.text;

import com.neuedu.eldercare.service.AccountService;
import com.neuedu.eldercare.service.AiMealService;
import com.neuedu.eldercare.service.MutationAudit;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * AI 膳食安全审查接口（仅管理员）：
 * 同步忌口/食品标签、审查指定星期排餐、一键替换冲突菜品。
 */
@RestController
@RequestMapping("/api/ai/meals")
public class AiMealController {

    private final AccountService accounts;
    private final AiMealService aiMeals;
    private final MutationAudit audit;

    public AiMealController(AccountService accounts, AiMealService aiMeals, MutationAudit audit) {
        this.accounts = accounts;
        this.aiMeals = aiMeals;
        this.audit = audit;
    }

    /** 重建长者忌口标签与食品属性标签。 */
    @PostMapping("/sync-tags")
    Object syncTags(@RequestHeader(value = "Authorization", required = false) String auth) {
        return aiMeals.syncTags(accounts.current(auth));
    }

    /** 审查指定星期的排餐，返回忌口冲突与替代建议。 */
    @PostMapping("/review")
    Object review(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return aiMeals.review(accounts.current(auth), text(body.get("weekDay")));
    }

    /** 一键替换冲突菜品（写入膳食日历，纳入操作审计）。 */
    @PostMapping("/replace")
    Object replace(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return audit.write(
                () -> accounts.current(auth),
                "UPDATE",
                "meals",
                u ->
                        aiMeals.replaceMeal(
                                u, number(body.get("mealId")), number(body.get("foodId"))));
    }
}
