package com.neuedu.eldercare;

import static com.neuedu.eldercare.Database.*;
import static com.neuedu.eldercare.Validations.*;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * 客户与床位服务：负责客户档案、床位占用 / 调换、护理级别与健康管家分配等业务。
 *
 * <p>所有"先读后写"的操作都在事务与行锁内完成，床位占用 / 释放依赖
 * {@link Database#claimBed} 的条件更新，多实例并发时仍能保证数据一致。
 */
@Service
public class CustomerService {

    final Database db;

    CustomerService(Database db) {
        this.db = db;
    }

    /** 校验普通管家只能访问本人负责的客户（管理员不受限）。 */
    void scopeCustomer(Map<String, Object> user, long customerId) {
        Map<String, Object> c = db.get("customers", customerId);
        if (!AccountService.admin(user) && number(c.get("userId")) != number(user.get("id")))
            throw new ApiException(403, "只能操作本人服务的客户");
    }

    /** 锁定客户行并校验权限与"未退住"状态，返回客户信息。 */
    Map<String, Object> activeCustomer(Map<String, Object> user, long id) {
        db.lockRow("customers", id);
        scopeCustomer(user, id);
        var c = db.get("customers", id);
        require(!"退住".equals(c.get("status")), "客户已退住");
        return c;
    }

    /** 查询所有护理级别及其包含的护理项目 id 列表。 */
    List<Map<String, Object>> levels() {
        List<Map<String, Object>> rows = db.all("care_levels");
        List<Map<String, Object>> links = db.all("level_items");
        for (var row : rows)
            row.put(
                    "itemIds",
                    links.stream()
                            .filter(l -> number(l.get("levelId")) == number(row.get("id")))
                            .map(l -> l.get("itemId"))
                            .toList());
        return rows;
    }

    /** 新增客户：校验信息、占用床位、写入入住历史。 */
    Map<String, Object> createCustomer(Map<String, Object> m) {
        validateCustomer(m, null);
        long bedId = number(m.get("bedId"));
        var bed = db.get("beds", bedId);
        require("空闲".equals(bed.get("status")), "该床位已被占用，请重新选择");
        m.put("status", "在住");
        m.put("roomNo", bed.get("roomNo"));
        m.putIfAbsent("buildingNo", "颐养一号楼");
        if (number(m.get("userId")) > 0) validateCaregiver(number(m.get("userId")));
        if (number(m.get("levelId")) > 0) validateLevel(number(m.get("levelId")));
        // 先条件更新占用床位再写入客户；并发事务只会有一个成功
        db.claimBed(bedId);
        var c = db.insert("customers", m);
        db.insert(
                "bed_history",
                map(
                        "customerId",
                        c.get("id"),
                        "bedId",
                        bedId,
                        "startDate",
                        m.get("checkinDate"),
                        "endDate",
                        m.get("expirationDate"),
                        "bedDetails",
                        "入住登记 · " + bed.get("bedNo"),
                        "active",
                        1));
        return c;
    }

    /** 修改客户：校验并更新信息，同步生效床位历史的到期日期。 */
    Map<String, Object> updateCustomer(long id, Map<String, Object> m, Map<String, Object> input) {
        var old = db.get("customers", id);
        require(number(m.get("bedId")) == number(old.get("bedId")), "请通过调换床位操作变更床位");
        m.put("status", old.get("status"));
        m.put("roomNo", old.get("roomNo"));
        validateCustomer(m, id);
        if (number(m.get("userId")) > 0) validateCaregiver(number(m.get("userId")));
        if (input.containsKey("levelId")
                && number(input.get("levelId")) != number(old.get("levelId")))
            setLevelInternal(id, input.get("levelId"));
        var result = db.update("customers", id, m);
        for (var h : db.findBy("bed_history", "customerId", id))
            if (Boolean.TRUE.equals(h.get("active")))
                db.update(
                        "bed_history",
                        number(h.get("id")),
                        map("endDate", m.get("expirationDate")));
        return result;
    }

    /** 校验客户基本信息（姓名、性别、身份证、入住日期等）。 */
    void validateCustomer(Map<String, Object> m, Long id) {
        required(
                m,
                "customerName",
                "customerSex",
                "idcard",
                "checkinDate",
                "expirationDate",
                "contactTel",
                "bedId");
        require(text(m.get("customerName")).length() <= 30, "姓名不超过30字");
        oneOf(m.get("customerSex"), "性别", "男", "女");
        long age = number(m.get("customerAge"));
        require(age >= 1 && age <= 120, "年龄应在1至120之间");
        require(text(m.get("idcard")).matches("[0-9]{17}[0-9Xx]"), "身份证号应为18位");
        require(text(m.get("contactTel")).matches("[0-9+() -]{6,20}"), "联系电话格式不正确");
        dates(m, "checkinDate", "expirationDate");
        require(
                db.all("customers").stream()
                        .noneMatch(
                                c ->
                                        (id == null || number(c.get("id")) != id)
                                                && text(c.get("idcard"))
                                                        .equals(text(m.get("idcard")))),
                "身份证号已登记");
    }

    /** 新增或修改护理级别，并同步其包含的护理项目关联。 */
    Map<String, Object> saveLevel(Long id, Map<String, Object> m) {
        required(m, "levelName");
        m.putIfAbsent("levelStatus", "启用");
        oneOf(m.get("levelStatus"), "级别状态", "启用", "停用");
        List<Long> items = new ArrayList<>();
        if (m.containsKey("itemIds")) {
            require(m.get("itemIds") instanceof Collection<?>, "itemIds应为数组");
            for (Object v : (Collection<?>) m.get("itemIds")) {
                long item = number(v);
                db.get("care_items", item);
                if (!items.contains(item)) items.add(item);
            }
        }
        var level = id == null ? db.insert("care_levels", m) : db.update("care_levels", id, m);
        long levelId = number(level.get("id"));
        if (m.containsKey("itemIds")) {
            for (var link : db.all("level_items"))
                if (number(link.get("levelId")) == levelId)
                    db.delete("level_items", number(link.get("id")));
            for (long item : items)
                db.insert("level_items", map("levelId", levelId, "itemId", item));
        }
        return levels().stream()
                .filter(l -> number(l.get("id")) == levelId)
                .findFirst()
                .orElseThrow();
    }

    /** 校验指定的健康管家存在、角色为 CARE 且已启用。 */
    void validateCaregiver(long id) {
        var u = db.get("users", id);
        require("CARE".equals(u.get("role")) && "启用".equals(u.get("status")), "请选择启用的健康管家");
    }

    /** 校验护理级别存在且已启用。 */
    void validateLevel(long id) {
        var l = db.get("care_levels", id);
        require("启用".equals(l.get("levelStatus")), "护理级别已停用");
    }

    /** 分配（或取消）客户的健康管家。 */
    public Object assign(Map<String, Object> user, long customerId, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    activeCustomer(user, customerId);
                    long caregiver = number(data.get("caregiverId"));
                    if (caregiver > 0) validateCaregiver(caregiver);
                    return db.update(
                            "customers",
                            customerId,
                            map("userId", caregiver == 0 ? null : caregiver));
                });
    }

    /** 调整客户的护理级别。 */
    public Object setLevel(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    activeCustomer(user, id);
                    setLevelInternal(id, data.get("levelId"));
                    return db.get("customers", id);
                });
    }

    /** 调整护理级别的内部实现：级别变更时清理旧级别对应的服务。 */
    void setLevelInternal(long id, Object value) {
        var c = db.get("customers", id);
        long level = number(value);
        if (level > 0) validateLevel(level);
        long old = number(c.get("levelId"));
        if (old != level) {
            for (var s : db.findBy("services", "customerId", id))
                if (number(s.get("levelId")) == old && old > 0)
                    db.delete("services", number(s.get("id")));
        }
        db.update("customers", id, map("levelId", level == 0 ? null : level));
    }

    /** 调换床位：释放原床、占用新床并写入调床历史。 */
    public Object transfer(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    var c = activeCustomer(user, id);
                    require("在住".equals(c.get("status")), "仅在住客户可以调换床位");
                    long oldBed = number(c.get("bedId")), newBed = number(data.get("bedId"));
                    var target = db.get("beds", newBed);
                    require("空闲".equals(target.get("status")), "目标床位已被占用");
                    require(
                            !"外出".equals(db.get("beds", oldBed).get("status")),
                            "客户外出期间不可调床，请先登记回院");
                    for (var h : db.findBy("bed_history", "customerId", id))
                        if (Boolean.TRUE.equals(h.get("active")))
                            db.update(
                                    "bed_history",
                                    number(h.get("id")),
                                    map("active", 0, "endDate", LocalDate.now().toString()));
                    db.claimBed(newBed);
                    db.releaseBed(oldBed, id);
                    db.update(
                            "customers", id, map("bedId", newBed, "roomNo", target.get("roomNo")));
                    db.insert(
                            "bed_history",
                            map(
                                    "customerId",
                                    id,
                                    "bedId",
                                    newBed,
                                    "startDate",
                                    LocalDate.now().toString(),
                                    "endDate",
                                    c.get("expirationDate"),
                                    "bedDetails",
                                    "调换床位 · " + text(data.get("reason")),
                                    "active",
                                    1));
                    return db.get("customers", id);
                });
    }

    /** 释放客户当前床位（退住 / 删除客户时调用）。 */
    void releaseBed(long customerId) {
        releaseBed(customerId, LocalDate.now().toString());
    }

    /** 释放客户当前床位，并关闭生效的床位历史。 */
    void releaseBed(long customerId, String endDate) {
        var c = db.get("customers", customerId);
        long bed = number(c.get("bedId"));
        boolean ownsBed = false;
        for (var h : db.findBy("bed_history", "customerId", customerId))
            if (Boolean.TRUE.equals(h.get("active"))) {
                if (number(h.get("bedId")) == bed) ownsBed = true;
                db.update("bed_history", number(h.get("id")), map("active", 0, "endDate", endDate));
            }
        if (bed > 0 && ownsBed) db.releaseBed(bed, customerId);
    }

    /** 编辑或删除床位历史记录。 */
    public Object history(
            Map<String, Object> user, long id, Map<String, Object> data, boolean remove) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("customers", number(db.get("bed_history", id).get("customerId")));
                    var h = db.get("bed_history", id);
                    if (remove) {
                        require(!Boolean.TRUE.equals(h.get("active")), "当前生效的床位记录不能删除");
                        db.delete("bed_history", id);
                        return map("message", "已移除历史记录");
                    }
                    date(data.get("endDate"), "结束日期");
                    require(
                            !date(data.get("endDate"), "结束日期")
                                    .isBefore(date(h.get("startDate"), "开始日期")),
                            "结束日期不可早于开始日期");
                    if (Boolean.TRUE.equals(h.get("active")))
                        db.update(
                                "customers",
                                number(h.get("customerId")),
                                map("expirationDate", data.get("endDate")));
                    return db.update("bed_history", id, map("endDate", data.get("endDate")));
                });
    }
}
