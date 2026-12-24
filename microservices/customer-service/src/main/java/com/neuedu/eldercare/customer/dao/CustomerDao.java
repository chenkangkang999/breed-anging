package com.neuedu.eldercare.customer.dao;

import java.util.List;
import java.util.Map;

/**
 * 客户表 DAO：负责 ec_customers（入住客户档案）的增删改查。
 */
public class CustomerDao {

    private final Database db;

    public CustomerDao(Database db) {
        this.db = db;
    }

    /** 查询全部客户。 */
    public List<Map<String, Object>> all() {
        return db.all("customers");
    }

    /** 按主键查询客户，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("customers", id);
    }

    /** 查询某位健康管家负责的全部客户。 */
    public List<Map<String, Object>> byCaregiver(long caregiverId) {
        return db.findBy("customers", "userId", caregiverId);
    }

    /** 按身份证号查询客户（唯一性校验使用）。 */
    public List<Map<String, Object>> byIdcard(String idcard) {
        return db.findBy("customers", "idcard", idcard);
    }

    /** 查询使用某个护理级别的全部客户（删除级别前的引用检查）。 */
    public List<Map<String, Object>> byLevel(long levelId) {
        return db.findBy("customers", "levelId", levelId);
    }

    /** 新增客户。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("customers", data);
    }

    /** 修改客户。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("customers", id, data);
    }

    /** 删除客户。 */
    public void delete(long id) {
        db.delete("customers", id);
    }
}
