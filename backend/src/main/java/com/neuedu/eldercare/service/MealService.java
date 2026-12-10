package com.neuedu.eldercare.service;

import static com.neuedu.eldercare.dao.Database.*;
import static com.neuedu.eldercare.service.Validations.*;

import com.neuedu.eldercare.dao.Database;
import com.neuedu.eldercare.dao.FoodDao;
import com.neuedu.eldercare.dao.MealDao;
import com.neuedu.eldercare.dao.PreferenceDao;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 膳食管理服务：负责食品库、每周膳食安排与客户饮食偏好的增删改查（仅管理员）。
 *
 * <p>膳食安排的新增 / 修改在数据库"膳食完整性锁"下校验同天同餐不重复；
 * 删除食品前会检查其是否已被膳食日历引用，避免日历中出现失效食品。
 */
@Service
public class MealService {

    private final Database db;
    private final FoodDao foods;
    private final MealDao meals;
    private final PreferenceDao preferences;

    public MealService(Database db) {
        this.db = db;
        this.foods = new FoodDao(db);
        this.meals = new MealDao(db);
        this.preferences = new PreferenceDao(db);
    }

    // ---------- 食品库 ----------

    /** 新增食品。 */
    public Object createFood(Map<String, Object> user, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    Map<String, Object> m = new LinkedHashMap<>(data);
                    validateFood(m);
                    return foods.insert(m);
                });
    }

    /** 修改食品。 */
    public Object updateFood(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("foods", id);
                    Map<String, Object> m = new LinkedHashMap<>(foods.byId(id));
                    m.putAll(data);
                    m.remove("id");
                    validateFood(m);
                    return foods.update(id, m);
                });
    }

    /** 删除食品：已被膳食日历引用的食品不能删除。 */
    public Object deleteFood(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockMealSchedule();
                    db.lockRow("foods", id);
                    foods.byId(id);
                    require(
                            meals.all().stream()
                                    .noneMatch(m -> number(m.get("foodId")) == id),
                            "食品已加入膳食日历，请先移除关联安排");
                    foods.delete(id);
                    return map("message", "已删除");
                });
    }

    /** 校验食品字段：名称、类型、价格为必填，价格为非负小数。 */
    private void validateFood(Map<String, Object> m) {
        required(m, "foodName", "foodType", "price");
        decimal(m.get("price"), "价格");
        m.putIfAbsent("isHalal", 0);
        require(number(m.get("isHalal")) == 0 || number(m.get("isHalal")) == 1, "清真标记应为0或1");
    }

    // ---------- 每周膳食安排 ----------

    /** 新增膳食安排（同天同餐不可重复安排同一食品）。 */
    public Object createMeal(Map<String, Object> user, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockMealSchedule();
                    Map<String, Object> m = new LinkedHashMap<>(data);
                    validateMeal(m, null);
                    return meals.insert(m);
                });
    }

    /** 修改膳食安排。 */
    public Object updateMeal(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockMealSchedule();
                    db.lockRow("meals", id);
                    Map<String, Object> m = new LinkedHashMap<>(meals.byId(id));
                    m.putAll(data);
                    m.remove("id");
                    validateMeal(m, id);
                    return meals.update(id, m);
                });
    }

    /** 删除膳食安排。 */
    public Object deleteMeal(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    meals.delete(id);
                    return map("message", "已删除");
                });
    }

    /** 校验膳食安排字段：星期、餐次、食品均为必填且取值合法；同天同餐食品不重复。 */
    private void validateMeal(Map<String, Object> m, Long excludeId) {
        required(m, "weekDay", "foodId", "mealType");
        oneOf(m.get("weekDay"), "星期", "周一", "周二", "周三", "周四", "周五", "周六", "周日");
        require(number(m.get("mealType")) >= 1 && number(m.get("mealType")) <= 3, "餐次应为1、2或3");
        foods.byId(number(m.get("foodId")));
        // 前置校验与数据库唯一索引双保险：同一天同一餐次不允许重复安排同一食品
        require(
                meals.all().stream()
                        .noneMatch(
                                r ->
                                        (excludeId == null || number(r.get("id")) != excludeId)
                                                && text(r.get("weekDay")).equals(text(m.get("weekDay")))
                                                && number(r.get("mealType")) == number(m.get("mealType"))
                                                && number(r.get("foodId")) == number(m.get("foodId"))),
                text(m.get("weekDay")) + mealTypeName(number(m.get("mealType"))) + "已安排该食品，请勿重复添加");
    }

    /** 餐次编号 -> 中文名。 */
    private static String mealTypeName(long mealType) {
        return switch ((int) mealType) {
            case 1 -> "早餐";
            case 2 -> "午餐";
            case 3 -> "晚餐";
            default -> "该餐次";
        };
    }

    // ---------- 客户饮食偏好 ----------

    /** 新增饮食偏好（每位客户仅能有一条）。 */
    public Object createPreference(Map<String, Object> user, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    Map<String, Object> m = new LinkedHashMap<>(data);
                    validatePreference(m, null);
                    return preferences.insert(m);
                });
    }

    /** 修改饮食偏好。 */
    public Object updatePreference(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("preferences", id);
                    Map<String, Object> m = new LinkedHashMap<>(preferences.byId(id));
                    m.putAll(data);
                    m.remove("id");
                    validatePreference(m, id);
                    return preferences.update(id, m);
                });
    }

    /** 删除饮食偏好。 */
    public Object deletePreference(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("preferences", id);
                    preferences.byId(id);
                    preferences.delete(id);
                    return map("message", "已删除");
                });
    }

    /** 校验饮食偏好：客户必须存在，且每位客户仅能有一条偏好记录。 */
    private void validatePreference(Map<String, Object> m, Long id) {
        positive(m.get("customerId"), "客户");
        db.get("customers", number(m.get("customerId")));
        require(
                preferences.all().stream()
                        .noneMatch(
                                r ->
                                        (id == null || number(r.get("id")) != id)
                                                && number(r.get("customerId"))
                                                        == number(m.get("customerId"))),
                "该客户已有饮食偏好，请直接修改");
    }
}
