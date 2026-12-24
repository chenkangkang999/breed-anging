package com.neuedu.eldercare.customer.dao;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 申请单 DAO：负责 ec_outings（外出申请）与 ec_checkouts（退住申请）的增删改查与审批写入。
 * 两类申请结构一致，通过申请类型（type）区分，仅允许 {@code outings} / {@code checkouts}。
 */
public class ApplicationDao {

    private final Database db;

    public ApplicationDao(Database db) {
        this.db = db;
    }

    /** 校验申请类型是否合法。 */
    private static String checked(String type) {
        if (!Set.of("outings", "checkouts").contains(type))
            throw new IllegalArgumentException("unknown application type");
        return type;
    }

    /** 查询某类申请的全部记录。 */
    public List<Map<String, Object>> all(String type) {
        return db.all(checked(type));
    }

    /** 按主键查询申请，不存在返回 404。 */
    public Map<String, Object> byId(String type, long id) {
        return db.get(checked(type), id);
    }

    /** 查询某客户提交的某类全部申请。 */
    public List<Map<String, Object>> byCustomer(String type, long customerId) {
        return db.findBy(checked(type), "customerId", customerId);
    }

    /** 提交申请。 */
    public Map<String, Object> insert(String type, Map<String, Object> data) {
        return db.insert(checked(type), data);
    }

    /** 修改申请。 */
    public Map<String, Object> update(String type, long id, Map<String, Object> data) {
        return db.update(checked(type), id, data);
    }

    /** 删除申请。 */
    public void delete(String type, long id) {
        db.delete(checked(type), id);
    }

    /** 以条件更新（compare-and-set）方式写入审批结果，防止重复审批。 */
    public void decide(String type, long id, Map<String, Object> patch) {
        db.decideApplication(type, id, patch);
    }
}
