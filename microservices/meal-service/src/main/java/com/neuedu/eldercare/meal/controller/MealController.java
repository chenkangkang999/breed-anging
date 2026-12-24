package com.neuedu.eldercare.meal.controller;

import com.neuedu.eldercare.meal.service.AccountService;
import com.neuedu.eldercare.meal.service.MealService;
import com.neuedu.eldercare.meal.service.MutationAudit;

import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Function;

/**
 * 膳食管理接口：食品库、每周膳食安排与客户饮食偏好的增删改，仅管理员可用。
 */
@RestController
@RequestMapping("/api")
public class MealController {

    private final AccountService accounts;
    private final MealService meals;
    private final MutationAudit audit;

    public MealController(AccountService accounts, MealService meals, MutationAudit audit) {
        this.accounts = accounts;
        this.meals = meals;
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

    // ---------- 食品库 ----------

    /** 新增食品。 */
    @PostMapping("/foods")
    Object createFood(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "foods", user -> meals.createFood(user, body));
    }

    /** 修改食品。 */
    @PutMapping("/foods/{id}")
    Object updateFood(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "UPDATE", "foods", user -> meals.updateFood(user, id, body));
    }

    /** 删除食品。 */
    @DeleteMapping("/foods/{id}")
    Object deleteFood(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "foods", user -> meals.deleteFood(user, id));
    }

    // ---------- 每周膳食安排 ----------

    /** 新增膳食安排。 */
    @PostMapping("/meals")
    Object createMeal(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "meals", user -> meals.createMeal(user, body));
    }

    /** 修改膳食安排。 */
    @PutMapping("/meals/{id}")
    Object updateMeal(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "UPDATE", "meals", user -> meals.updateMeal(user, id, body));
    }

    /** 删除膳食安排。 */
    @DeleteMapping("/meals/{id}")
    Object deleteMeal(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "meals", user -> meals.deleteMeal(user, id));
    }

    // ---------- 客户饮食偏好 ----------

    /** 新增饮食偏好。 */
    @PostMapping("/preferences")
    Object createPreference(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "preferences", user -> meals.createPreference(user, body));
    }

    /** 修改饮食偏好。 */
    @PutMapping("/preferences/{id}")
    Object updatePreference(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "UPDATE", "preferences", user -> meals.updatePreference(user, id, body));
    }

    /** 删除饮食偏好。 */
    @DeleteMapping("/preferences/{id}")
    Object deletePreference(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "preferences", user -> meals.deletePreference(user, id));
    }
}
