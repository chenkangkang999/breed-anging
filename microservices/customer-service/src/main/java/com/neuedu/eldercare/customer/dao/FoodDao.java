package com.neuedu.eldercare.customer.dao;

import java.util.List;
import java.util.Map;

/**
 * 食品表 DAO：负责 ec_foods（膳食食品库）的增删改查。
 */
public class FoodDao {

    private final Database db;

    public FoodDao(Database db) {
        this.db = db;
    }

    /** 查询全部食品。 */
    public List<Map<String, Object>> all() {
        return db.all("foods");
    }

    /** 按主键查询食品，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("foods", id);
    }

    /** 按食品名称查询（名称唯一性校验使用）。 */
    public List<Map<String, Object>> byName(String foodName) {
        return db.findBy("foods", "foodName", foodName);
    }

    /** 新增食品。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("foods", data);
    }

    /** 修改食品。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("foods", id, data);
    }

    /** 删除食品。 */
    public void delete(long id) {
        db.delete("foods", id);
    }
}
