package com.neuedu.eldercare.platform.dao;

import java.util.List;
import java.util.Map;

/**
 * 床位历史表 DAO：负责 ec_bed_history（客户床位使用记录）的增删改查。
 */
public class BedHistoryDao {

    private final Database db;

    public BedHistoryDao(Database db) {
        this.db = db;
    }

    /** 查询全部床位使用记录。 */
    public List<Map<String, Object>> all() {
        return db.all("bed_history");
    }

    /** 按主键查询记录，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("bed_history", id);
    }

    /** 查询某客户的全部床位使用记录。 */
    public List<Map<String, Object>> byCustomer(long customerId) {
        return db.findBy("bed_history", "customerId", customerId);
    }

    /** 新增床位使用记录。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("bed_history", data);
    }

    /** 修改床位使用记录。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("bed_history", id, data);
    }

    /** 删除床位使用记录。 */
    public void delete(long id) {
        db.delete("bed_history", id);
    }
}
