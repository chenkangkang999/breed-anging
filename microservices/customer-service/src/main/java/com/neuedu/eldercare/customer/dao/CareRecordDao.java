package com.neuedu.eldercare.customer.dao;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * 护理记录表 DAO：负责 ec_care_records（日常护理记录）的增删改查与今日数量统计。
 */
public class CareRecordDao {

    private final Database db;

    public CareRecordDao(Database db) {
        this.db = db;
    }

    /** 查询全部护理记录。 */
    public List<Map<String, Object>> all() {
        return db.all("care_records");
    }

    /** 按主键查询记录，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("care_records", id);
    }

    /** 查询某客户的全部护理记录。 */
    public List<Map<String, Object>> byCustomer(long customerId) {
        return db.findBy("care_records", "customerId", customerId);
    }

    /** 新增护理记录。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("care_records", data);
    }

    /** 删除护理记录。 */
    public void delete(long id) {
        db.delete("care_records", id);
    }

    /** 统计今日（管理员视角）全部护理记录数。 */
    public long countTodayForAdmin() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        String start = today.toString(), end = today.plusDays(1).toString();
        return db.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ec_care_records WHERE nursing_time>=? AND nursing_time<?",
                Long.class,
                start,
                end);
    }

    /** 统计今日某位健康管家负责客户的护理记录数。 */
    public long countTodayForCaregiver(long caregiverId) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        String start = today.toString(), end = today.plusDays(1).toString();
        return db.jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM ec_care_records r JOIN ec_customers c ON c.id=r.customer_id
                WHERE c.user_id=? AND r.nursing_time>=? AND r.nursing_time<?
                """,
                Long.class,
                caregiverId,
                start,
                end);
    }
}
