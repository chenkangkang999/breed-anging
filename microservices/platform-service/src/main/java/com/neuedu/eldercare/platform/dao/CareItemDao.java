package com.neuedu.eldercare.platform.dao;

import java.util.List;
import java.util.Map;

/**
 * 护理项目表 DAO：负责 ec_care_items（护理项目）的增删改查。
 */
public class CareItemDao {

    private final Database db;

    public CareItemDao(Database db) {
        this.db = db;
    }

    /** 查询全部护理项目。 */
    public List<Map<String, Object>> all() {
        return db.all("care_items");
    }

    /** 按主键查询项目，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("care_items", id);
    }

    /** 按项目编号查询（编号唯一性校验使用）。 */
    public List<Map<String, Object>> bySerialNumber(String serialNumber) {
        return db.findBy("care_items", "serialNumber", serialNumber);
    }

    /** 新增护理项目。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("care_items", data);
    }

    /** 修改护理项目。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("care_items", id, data);
    }

    /** 删除护理项目。 */
    public void delete(long id) {
        db.delete("care_items", id);
    }
}
