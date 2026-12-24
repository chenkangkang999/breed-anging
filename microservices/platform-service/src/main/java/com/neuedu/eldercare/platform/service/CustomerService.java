package com.neuedu.eldercare.platform.service;

import static com.neuedu.eldercare.platform.dao.Database.*;
import static com.neuedu.eldercare.platform.service.Validations.*;

import com.neuedu.eldercare.platform.ApiException;
import com.neuedu.eldercare.platform.dao.*;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * 客户与床位服务：负责客户档案的新增 / 修改 / 删除、床位占用与调换、
 * 护理级别与健康管家分配等业务。
 *
 * <p>所有"先读后写"的操作都在事务与行锁内完成，床位占用 / 释放依赖
 * {@link BedDao} 的条件更新，多实例并发时仍能保证数据一致。
 */
@Service
public class CustomerService {

    private final Database db;
    private final CustomerDao customers;
    private final BedDao beds;
    private final BedHistoryDao histories;
    private final UserDao users;
    private final CareLevelDao careLevels;
    private final ServiceDao services;
    private final ApplicationDao applications;
    private final CareRecordDao careRecords;
    private final PreferenceDao preferences;

    public CustomerService(Database db) {
        this.db = db;
        this.customers = new CustomerDao(db);
        this.beds = new BedDao(db);
        this.histories = new BedHistoryDao(db);
        this.users = new UserDao(db);
        this.careLevels = new CareLevelDao(db);
        this.services = new ServiceDao(db);
        this.applications = new ApplicationDao(db);
        this.careRecords = new CareRecordDao(db);
        this.preferences = new PreferenceDao(db);
    }

    /** 校验普通管家只能访问本人负责的客户（管理员不受限）。 */
    void scopeCustomer(Map<String, Object> user, long customerId) {
        Map<String, Object> c = customers.byId(customerId);
        if (!AccountService.admin(user) && number(c.get("userId")) != number(user.get("id")))
            throw new ApiException(403, "只能操作本人服务的客户");
    }

    /** 锁定客户行并校验权限与"未退住"状态，返回客户信息。 */
    Map<String, Object> activeCustomer(Map<String, Object> user, long id) {
        db.lockRow("customers", id);
        scopeCustomer(user, id);
        var c = customers.byId(id);
        require(!"退住".equals(c.get("status")), "客户已退住");
        return c;
    }

    // ---------- 客户档案 ----------

    /** 新增入住客户（仅管理员）：校验信息、占用床位、写入入住历史。 */
    public Object create(Map<String, Object> user, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(() -> createCustomer(data));
    }

    /** 修改客户档案（仅管理员）：同步生效床位历史的到期日期。 */
    public Object update(Map<String, Object> user, long id, Map<String, Object> input) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("customers", id);
                    Map<String, Object> m = new LinkedHashMap<>(customers.byId(id));
                    m.putAll(input);
                    m.remove("id");
                    return updateCustomer(id, m, input);
                });
    }

    /** 删除客户（仅管理员）：释放床位并级联删除关联记录。 */
    public Object delete(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("customers", id);
                    customers.byId(id);
                    releaseBed(id);
                    for (var h : histories.byCustomer(id)) histories.delete(number(h.get("id")));
                    for (var s : services.byCustomer(id)) services.delete(number(s.get("id")));
                    for (var r : careRecords.byCustomer(id)) careRecords.delete(number(r.get("id")));
                    for (var o : applications.byCustomer("outings", id))
                        applications.delete("outings", number(o.get("id")));
                    for (var o : applications.byCustomer("checkouts", id))
                        applications.delete("checkouts", number(o.get("id")));
                    for (var p : preferences.byCustomer(id)) preferences.delete(number(p.get("id")));
                    customers.delete(id);
                    return map("message", "已删除");
                });
    }

    /** 新增客户：校验信息、占用床位、写入入住历史。 */
    private Map<String, Object> createCustomer(Map<String, Object> m) {
        validateCustomer(m, null);
        long bedId = number(m.get("bedId"));
        var bed = beds.byId(bedId);
        require("空闲".equals(bed.get("status")), "该床位已被占用，请重新选择");
        m.put("status", "在住");
        m.put("roomNo", bed.get("roomNo"));
        m.putIfAbsent("buildingNo", "颐养一号楼");
        if (number(m.get("userId")) > 0) validateCaregiver(number(m.get("userId")));
        if (number(m.get("levelId")) > 0) validateLevel(number(m.get("levelId")));
        // 先条件更新占用床位再写入客户；并发事务只会有一个成功
        beds.claim(bedId);
        var c = customers.insert(m);
        histories.insert(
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
    private Map<String, Object> updateCustomer(long id, Map<String, Object> m, Map<String, Object> input) {
        var old = customers.byId(id);
        require(number(m.get("bedId")) == number(old.get("bedId")), "请通过调换床位操作变更床位");
        m.put("status", old.get("status"));
        m.put("roomNo", old.get("roomNo"));
        validateCustomer(m, id);
        if (number(m.get("userId")) > 0) validateCaregiver(number(m.get("userId")));
        if (input.containsKey("levelId")
                && number(input.get("levelId")) != number(old.get("levelId")))
            setLevelInternal(id, input.get("levelId"));
        var result = customers.update(id, m);
        for (var h : histories.byCustomer(id))
            if (Boolean.TRUE.equals(h.get("active")))
                histories.update(
                        number(h.get("id")),
                        map("endDate", m.get("expirationDate")));
        return result;
    }

    /** 校验客户基本信息（姓名、性别、身份证、入住日期等）。 */
    private void validateCustomer(Map<String, Object> m, Long id) {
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
                customers.all().stream()
                        .noneMatch(
                                c ->
                                        (id == null || number(c.get("id")) != id)
                                                && text(c.get("idcard"))
                                                        .equals(text(m.get("idcard")))),
                "身份证号已登记");
    }

    /** 校验指定的健康管家存在、角色为 CARE 且已启用。 */
    void validateCaregiver(long id) {
        var u = users.byId(id);
        require("CARE".equals(u.get("role")) && "启用".equals(u.get("status")), "请选择启用的健康管家");
    }

    /** 校验护理级别存在且已启用。 */
    void validateLevel(long id) {
        var l = careLevels.byId(id);
        require("启用".equals(l.get("levelStatus")), "护理级别已停用");
    }

    // ---------- 分配与级别 ----------

    /** 分配（或取消）客户的健康管家。 */
    public Object assign(Map<String, Object> user, long customerId, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    activeCustomer(user, customerId);
                    long caregiver = number(data.get("caregiverId"));
                    if (caregiver > 0) validateCaregiver(caregiver);
                    return customers.update(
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
                    return customers.byId(id);
                });
    }

    /** 调整护理级别的内部实现：级别变更时清理旧级别对应的服务。 */
    private void setLevelInternal(long id, Object value) {
        var c = customers.byId(id);
        long level = number(value);
        if (level > 0) validateLevel(level);
        long old = number(c.get("levelId"));
        if (old != level) {
            for (var s : services.byCustomer(id))
                if (number(s.get("levelId")) == old && old > 0)
                    services.delete(number(s.get("id")));
        }
        customers.update(id, map("levelId", level == 0 ? null : level));
    }

    // ---------- 床位调换 ----------

    /** 调换床位：释放原床、占用新床并写入调床历史。 */
    public Object transfer(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    var c = activeCustomer(user, id);
                    require("在住".equals(c.get("status")), "仅在住客户可以调换床位");
                    long oldBed = number(c.get("bedId")), newBed = number(data.get("bedId"));
                    var target = beds.byId(newBed);
                    require("空闲".equals(target.get("status")), "目标床位已被占用");
                    require(
                            !"外出".equals(beds.byId(oldBed).get("status")),
                            "客户外出期间不可调床，请先登记回院");
                    for (var h : histories.byCustomer(id))
                        if (Boolean.TRUE.equals(h.get("active")))
                            histories.update(
                                    number(h.get("id")),
                                    map("active", 0, "endDate", LocalDate.now().toString()));
                    beds.claim(newBed);
                    beds.release(oldBed, id);
                    customers.update(id, map("bedId", newBed, "roomNo", target.get("roomNo")));
                    histories.insert(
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
                    return customers.byId(id);
                });
    }

    /** 释放客户当前床位（退住 / 删除客户时调用）。 */
    void releaseBed(long customerId) {
        releaseBed(customerId, LocalDate.now().toString());
    }

    /** 释放客户当前床位，并关闭生效的床位历史。 */
    void releaseBed(long customerId, String endDate) {
        var c = customers.byId(customerId);
        long bed = number(c.get("bedId"));
        boolean ownsBed = false;
        for (var h : histories.byCustomer(customerId))
            if (Boolean.TRUE.equals(h.get("active"))) {
                if (number(h.get("bedId")) == bed) ownsBed = true;
                histories.update(number(h.get("id")), map("active", 0, "endDate", endDate));
            }
        if (bed > 0 && ownsBed) beds.release(bed, customerId);
    }

    // ---------- 床位使用历史 ----------

    /** 编辑或删除床位历史记录。 */
    public Object history(
            Map<String, Object> user, long id, Map<String, Object> data, boolean remove) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow(
                            "customers", number(histories.byId(id).get("customerId")));
                    var h = histories.byId(id);
                    if (remove) {
                        require(!Boolean.TRUE.equals(h.get("active")), "当前生效的床位记录不能删除");
                        histories.delete(id);
                        return map("message", "已移除历史记录");
                    }
                    date(data.get("endDate"), "结束日期");
                    require(
                            !date(data.get("endDate"), "结束日期")
                                    .isBefore(date(h.get("startDate"), "开始日期")),
                            "结束日期不可早于开始日期");
                    if (Boolean.TRUE.equals(h.get("active")))
                        customers.update(
                                number(h.get("customerId")),
                                map("expirationDate", data.get("endDate")));
                    return histories.update(id, map("endDate", data.get("endDate")));
                });
    }
}
