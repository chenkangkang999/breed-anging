package com.neuedu.eldercare.customer.dao;

import static com.neuedu.eldercare.customer.dao.Database.number;

import com.neuedu.eldercare.customer.ApiException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 膳食安排 DAO：负责 ec_meals（每周膳食日历）的增删改查。
 *
 * <p>新增与修改前都会在"膳食完整性锁 + 唯一性校验"下执行， 保证同一天同一餐不会重复安排同一食品。
 */
public class MealDao {

    private final Database db;

    public MealDao(Database db) {
        this.db = db;
    }

    /** 查询全部膳食安排。 */
    public List<Map<String, Object>> all() {
        return db.all("meals");
    }

    /** 按主键查询安排，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("meals", id);
    }

    /** 新增膳食安排（需在事务内调用）：先加膳食完整性锁并校验唯一性，再写入。 */
    public Map<String, Object> insert(Map<String, Object> input) {
        db.requireTransaction();
        checkSchedule(input, -1L);
        return db.insert("meals", input);
    }

    /** 修改膳食安排（需在事务内调用）：把新值与旧记录合并后校验唯一性，再更新。 */
    public Map<String, Object> update(long id, Map<String, Object> input) {
        db.requireTransaction();
        Map<String, Object> merged = new LinkedHashMap<>(byId(id));
        merged.putAll(input);
        checkSchedule(merged, id);
        return db.update("meals", id, input);
    }

    /** 删除膳食安排（需在事务内调用）：加膳食完整性锁后删除。 */
    public void delete(long id) {
        db.requireTransaction();
        db.lockMealSchedule();
        db.delete("meals", id);
    }

    /** 校验膳食安排唯一性：同一天同一餐不允许重复安排同一食品。 */
    private void checkSchedule(Map<String, Object> input, long id) {
        db.lockMealSchedule();
        long count =
                db.jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ec_meals WHERE week_day=? AND meal_type=? AND"
                                + " food_id=? AND id<>?",
                        Long.class,
                        input.get("weekDay"),
                        input.get("mealType"),
                        input.get("foodId"),
                        id);
        if (count > 0) {
            String mealName =
                    switch ((int) number(input.get("mealType"))) {
                        case 1 -> "早餐";
                        case 2 -> "午餐";
                        case 3 -> "晚餐";
                        default -> "该餐次";
                    };
            throw new ApiException(409, input.get("weekDay") + mealName + "已安排该食品，请勿重复添加");
        }
    }
}
