package com.neuedu.eldercare.customer.service;

import static com.neuedu.eldercare.customer.dao.Database.*;
import static com.neuedu.eldercare.customer.service.Validations.*;

import com.neuedu.eldercare.customer.ApiException;
import com.neuedu.eldercare.customer.dao.ApplicationDao;
import com.neuedu.eldercare.customer.dao.BedDao;
import com.neuedu.eldercare.customer.dao.CustomerDao;
import com.neuedu.eldercare.customer.dao.Database;

import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;

/**
 * 申请审批域：负责外出 / 退住申请的提交、审批、撤回与回院登记。
 *
 * <p>审批通过后会联动更新床位与客户状态；审批写入使用条件更新（compare-and-set），
 * 重复审批或并发审批只会生效一次。
 */
@Service
public class ApprovalService {

    private final Database db;
    private final CustomerService customers;
    private final ApplicationDao applications;
    private final BedDao beds;
    private final CustomerDao customerDao;

    public ApprovalService(Database db, CustomerService customers) {
        this.db = db;
        this.customers = customers;
        this.applications = new ApplicationDao(db);
        this.beds = new BedDao(db);
        this.customerDao = new CustomerDao(db);
    }

    /** 把退住类型编码转换为中文描述。 */
    static String retreatType(Object v) {
        return switch (text(v)) {
            case "0" -> "正常退住";
            case "1" -> "死亡退住";
            case "2" -> "保留床位";
            default -> text(v);
        };
    }

    /** 提交外出 / 退住申请（客户或管家提交，需管理员审批）。 */
    public Object apply(Map<String, Object> user, String type, Map<String, Object> input) {
        return db.mutate(
                () -> {
                    Map<String, Object> m = new LinkedHashMap<>(input);
                    long customer = number(m.get("customerId"));
                    var c = customers.activeCustomer(user, customer);
                    require("在住".equals(c.get("status")), "仅在住客户可提交申请");
                    require(
                            applications.byCustomer(type, customer).stream()
                                    .noneMatch(r -> number(r.get("auditStatus")) == 0),
                            "客户已有待审批申请");
                    if (type.equals("outings")) {
                        required(
                                m,
                                "outgoingReason",
                                "outgoingTime",
                                "expectedReturnTime",
                                "escorted",
                                "relation",
                                "escortedTel");
                        LocalDateTime outgoing = dateTime(m.get("outgoingTime"), "外出时间"),
                                expected = dateTime(m.get("expectedReturnTime"), "预计回院时间");
                        require(!expected.isBefore(outgoing), "预计回院时间不能早于外出时间");
                        m.put("outgoingTime", outgoing.toString());
                        m.put("expectedReturnTime", expected.toString());
                        require(
                                applications.all("outings").stream()
                                        .noneMatch(
                                                r ->
                                                        number(r.get("customerId")) == customer
                                                                && number(r.get("auditStatus")) == 1
                                                                && text(r.get("actualReturnTime"))
                                                                        .isEmpty()),
                                "客户仍在外出中，请先登记回院");
                        m.put("actualReturnTime", null);
                    } else {
                        required(m, "retreatTime", "retreatType", "retreatReason");
                        date(m.get("retreatTime"), "退住日期");
                        require(
                                !date(m.get("retreatTime"), "退住日期")
                                        .isBefore(date(c.get("checkinDate"), "入住日期")),
                                "退住日期不能早于入住日期");
                        m.put("retreatType", retreatType(m.get("retreatType")));
                        oneOf(m.get("retreatType"), "退住类型", "正常退住", "死亡退住", "保留床位");
                    }
                    m.put("auditStatus", 0);
                    m.put("auditPerson", null);
                    m.put("auditTime", null);
                    m.put("createdBy", user.get("id"));
                    return applications.insert(type, m);
                });
    }

    /** 审批外出 / 退住申请，通过后联动更新床位与客户状态。 */
    public Object approve(
            Map<String, Object> user, String type, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    long customer = number(applications.byId(type, id).get("customerId"));
                    db.lockRow("customers", customer);
                    // 加客户锁之后重新读取申请，避免使用加锁前的过期快照
                    var application = applications.byId(type, id);
                    require(number(application.get("auditStatus")) == 0, "该申请已审批，不能重复操作");
                    require(data.get("approved") instanceof Boolean, "approved必须是布尔值");
                    boolean approved = Boolean.TRUE.equals(data.get("approved"));
                    var c = customerDao.byId(customer);
                    long bed = number(c.get("bedId"));
                    Map<String, Object> patch =
                            map(
                                    "auditStatus",
                                    approved ? 1 : 2,
                                    "auditPerson",
                                    user.get("nickname"),
                                    "auditTime",
                                    LocalDate.now().toString(),
                                    "remarks",
                                    data.containsKey("remark")
                                            ? data.get("remark")
                                            : application.get("remarks"));
                    // 条件更新保证即使多个应用实例并发，也只有一个审批结果能写入
                    applications.decide(type, id, patch);
                    if (approved) {
                        require("在住".equals(c.get("status")), "客户已不在住，无法批准此申请");
                        if (type.equals("outings")) {
                            require("有人".equals(beds.byId(bed).get("status")), "客户已外出");
                            beds.changeOccupiedStatus(bed, customer, "有人", "外出");
                        } else if ("保留床位".equals(application.get("retreatType"))) {
                            String previous = text(beds.byId(bed).get("status"));
                            require(Set.of("有人", "外出").contains(previous), "床位状态不一致");
                            beds.changeOccupiedStatus(bed, customer, previous, "有人");
                            customerDao.update(customer, map("status", "保留床位"));
                        } else {
                            customers.releaseBed(customer, text(application.get("retreatTime")));
                            customerDao.update(customer, map("status", "退住"));
                        }
                    }
                    return applications.byId(type, id);
                });
    }

    /** 撤回待审批的外出 / 退住申请。 */
    public Object withdraw(Map<String, Object> user, String type, long id) {
        return db.mutate(
                () -> {
                    long customer = number(applications.byId(type, id).get("customerId"));
                    db.lockRow("customers", customer);
                    var row = applications.byId(type, id);
                    customers.scopeCustomer(user, customer);
                    require(number(row.get("auditStatus")) == 0, "只有待审批申请可以撤回");
                    if (!AccountService.admin(user) && number(row.get("createdBy")) != number(user.get("id")))
                        throw new ApiException(403, "仅可撤回本人提交的申请");
                    applications.delete(type, id);
                    return map("message", "申请已撤回");
                });
    }

    /** 登记外出客户回院，床位状态由"外出"恢复为"有人"。 */
    public Object returnHome(Map<String, Object> user, long id, Map<String, Object> data) {
        return db.mutate(
                () -> {
                    long customer = number(applications.byId("outings", id).get("customerId"));
                    var c = customers.activeCustomer(user, customer);
                    var row = applications.byId("outings", id);
                    require(number(row.get("auditStatus")) == 1, "仅已批准的外出可登记回院");
                    require(text(row.get("actualReturnTime")).isEmpty(), "该申请已登记回院");
                    String actual = text(data.get("actualReturnTime"));
                    if (actual.isBlank())
                        actual = LocalDateTime.now().withSecond(0).withNano(0).toString();
                    LocalDateTime time = dateTime(actual, "实际回院时间");
                    require(
                            !time.isBefore(dateTime(row.get("outgoingTime"), "外出时间")),
                            "实际回院时间不能早于外出时间");
                    require(!time.isAfter(LocalDateTime.now()), "实际回院时间不能在未来");
                    beds.changeOccupiedStatus(number(c.get("bedId")), customer, "外出", "有人");
                    return applications.update("outings", id, map("actualReturnTime", time.toString()));
                });
    }
}
