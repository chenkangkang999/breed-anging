package com.neuedu.eldercare.platform.dao;

import java.util.List;
import java.util.Map;

/**
 * 膳食偏好表 DAO：负责 ec_preferences（客户饮食偏好）的增删改查。
 */
public class PreferenceDao {

    private final Database db;

    public PreferenceDao(Database db) {
        this.db = db;
    }

    /** 查询全部膳食偏好。 */
    public List<Map<String, Object>> all() {
        return db.all("preferences");
    }

    /** 按主键查询偏好，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("preferences", id);
    }

    /** 查询某客户的膳食偏好。 */
    public List<Map<String, Object>> byCustomer(long customerId) {
        return db.findBy("preferences", "customerId", customerId);
    }

    /** 新增膳食偏好。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("preferences", data);
    }

    /** 修改膳食偏好。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("preferences", id, data);
    }

    /** 删除膳食偏好。 */
    public void delete(long id) {
        db.delete("preferences", id);
    }
}
