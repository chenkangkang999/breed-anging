package com.neuedu.eldercare.platform.dao;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 护理服务表 DAO：负责 ec_services（客户已购护理服务）的增删改查与余量扣减。
 */
public class ServiceDao {

    private final Database db;

    public ServiceDao(Database db) {
        this.db = db;
    }

    /** 查询全部护理服务。 */
    public List<Map<String, Object>> all() {
        return db.all("services");
    }

    /** 按主键查询服务，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("services", id);
    }

    /** 查询某客户已购的全部护理服务。 */
    public List<Map<String, Object>> byCustomer(long customerId) {
        return db.findBy("services", "customerId", customerId);
    }

    /** 查询某客户购买的指定项目服务（重复购买校验使用）。 */
    public Optional<Map<String, Object>> byCustomerAndItem(long customerId, long itemId) {
        return byCustomer(customerId).stream()
                .filter(s -> Database.number(s.get("itemId")) == itemId)
                .findFirst();
    }

    /** 查询购买了某个护理项目的全部服务（删除项目前的引用检查）。 */
    public List<Map<String, Object>> byItem(long itemId) {
        return db.findBy("services", "itemId", itemId);
    }

    /** 新增护理服务。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("services", data);
    }

    /** 修改护理服务（如续费）。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("services", id, data);
    }

    /** 删除护理服务。 */
    public void delete(long id) {
        db.delete("services", id);
    }

    /** 原子扣减服务余量：余量不足、过期或项目停用时失败。 */
    public void consume(long serviceId, long customerId, long itemId, long count, LocalDate careDay) {
        db.consumeService(serviceId, customerId, itemId, count, careDay);
    }
}
