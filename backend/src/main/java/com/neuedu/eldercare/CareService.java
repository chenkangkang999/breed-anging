package com.neuedu.eldercare;

import static com.neuedu.eldercare.Database.*;
import static com.neuedu.eldercare.Validations.*;

import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * 护理服务域：负责护理服务的购买、续费、移除，以及日常护理记录的录入与删除。
 *
 * <p>护理记录的写入会原子扣减服务余量（{@link Database#consumeService}），
 * 任何一步校验失败都会随事务整体回滚，保证余量与记录始终一致。
 */
@Service
public class CareService {

    final Database db;
    private final CustomerService customers;

    CareService(Database db, CustomerService customers) {
        this.db = db;
        this.customers = customers;
    }

    /** 购买护理服务（单个或批量）。 */
    public Object purchase(Map<String, Object> user, Map<String, Object> data, boolean batch) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    long customer = number(data.get("customerId"));
                    customers.activeCustomer(user, customer);
                    if (!batch) return purchaseOne(customer, data);
                    require(data.get("itemIds") instanceof Collection<?>, "请选择护理项目");
                    List<Map<String, Object>> results = new ArrayList<>();
                    for (Object item : (Collection<?>) data.get("itemIds")) {
                        Map<String, Object> m = new LinkedHashMap<>(data);
                        m.put("itemId", item);
                        results.add(purchaseOne(customer, m));
                    }
                    require(!results.isEmpty(), "请选择至少一个护理项目");
                    return results;
                });
    }

    /** 购买单个护理服务：校验项目状态、有效期与级别归属。 */
    Map<String, Object> purchaseOne(long customer, Map<String, Object> m) {
        long item = number(m.get("itemId"));
        var project = db.get("care_items", item);
        require("启用".equals(project.get("status")), "该护理项目已停用");
        positive(m.get("nurseNumber"), "购买数量");
        dates(m, "buyTime", "maturityTime");
        require(!date(m.get("maturityTime"), "到期日期").isBefore(LocalDate.now()), "到期日期不能早于今天");
        if (db.findBy("services", "customerId", customer).stream()
                .anyMatch(s -> number(s.get("itemId")) == item))
            throw new ApiException(409, "已购买该项目，请使用续费功能");
        long level = number(m.get("levelId"));
        if (level > 0) {
            require(number(db.get("customers", customer).get("levelId")) == level, "级别与客户护理级别不一致");
            require(
                    db.all("level_items").stream()
                            .anyMatch(
                                    l ->
                                            number(l.get("levelId")) == level
                                                    && number(l.get("itemId")) == item),
                    "项目不属于该护理级别");
        }
        return db.insert(
                "services",
                map(
                        "customerId",
                        customer,
                        "itemId",
                        item,
                        "levelId",
                        level == 0 ? null : level,
                        "nurseNumber",
                        number(m.get("nurseNumber")),
                        "buyTime",
                        m.get("buyTime"),
                        "maturityTime",
                        m.get("maturityTime")));
    }

    /** 续费护理服务：累加余量并延长到期日。 */
    public Object renew(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    customers.activeCustomer(user, number(db.get("services", id).get("customerId")));
                    db.lockRow("services", id);
                    var s = db.get("services", id);
                    positive(data.get("nurseNumber"), "新增数量");
                    LocalDate end = date(data.get("maturityTime"), "到期日期");
                    require(!end.isBefore(LocalDate.now()), "到期日期不可早于今天");
                    require(!end.isBefore(date(s.get("maturityTime"), "原到期日期")), "续费不能缩短原有效期");
                    long remaining;
                    try {
                        remaining =
                                Math.addExact(
                                        number(s.get("nurseNumber")),
                                        number(data.get("nurseNumber")));
                    } catch (ArithmeticException e) {
                        throw new ApiException(400, "续费数量超出范围");
                    }
                    return db.update(
                            "services",
                            id,
                            map("nurseNumber", remaining, "maturityTime", end.toString()));
                });
    }

    /** 移除客户已购买的护理服务。 */
    public Object removeService(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    long customer = number(db.get("services", id).get("customerId"));
                    db.lockRow("customers", customer);
                    db.delete("services", id);
                    return map("message", "已移除服务");
                });
    }

    /** 录入日常护理记录：校验服务有效性并原子扣减余量。 */
    public Object care(Map<String, Object> user, Map<String, Object> data) {
        return db.mutate(
                () -> {
                    long customer = number(data.get("customerId"));
                    var c = customers.activeCustomer(user, customer);
                    require("在住".equals(c.get("status")), "仅在住客户可执行日常护理");
                    var bed = db.get("beds", number(c.get("bedId")));
                    require(!"外出".equals(bed.get("status")), "客户外出期间不可录入护理");
                    long item = number(data.get("itemId"));
                    Map<String, Object> service;
                    if (number(data.get("serviceId")) > 0) {
                        service = db.get("services", number(data.get("serviceId")));
                        if (item == 0) item = number(service.get("itemId"));
                    } else {
                        long finalItem = item;
                        service =
                                db.findBy("services", "customerId", customer).stream()
                                        .filter(s -> number(s.get("itemId")) == finalItem)
                                        .findFirst()
                                        .orElseThrow(() -> new ApiException(400, "该客户尚未购买此护理服务"));
                    }
                    require(
                            number(service.get("customerId")) == customer
                                    && number(service.get("itemId")) == item,
                            "护理服务与客户、项目不匹配");
                    require("启用".equals(db.get("care_items", item).get("status")), "护理项目已停用");
                    positive(data.get("nursingCount"), "护理数量");
                    require(
                            number(data.get("nursingCount")) <= number(service.get("nurseNumber")),
                            "服务剩余数量不足，请先续费");
                    required(data, "nursingTime", "nursingContent");
                    LocalDateTime time;
                    try {
                        time = LocalDateTime.parse(text(data.get("nursingTime")));
                    } catch (DateTimeParseException e) {
                        throw new ApiException(400, "护理时间格式不正确");
                    }
                    require(!time.isAfter(LocalDateTime.now().plusMinutes(5)), "护理时间不能在未来");
                    LocalDate careDay = time.toLocalDate();
                    require(
                            !date(service.get("maturityTime"), "服务到期日").isBefore(LocalDate.now()),
                            "护理服务已到期，请先续费");
                    require(
                            !careDay.isBefore(date(service.get("buyTime"), "服务购买日"))
                                    && !careDay.isAfter(date(service.get("maturityTime"), "服务到期日")),
                            "护理时间不在服务有效期内");
                    db.consumeService(
                            number(service.get("id")),
                            customer,
                            item,
                            number(data.get("nursingCount")),
                            careDay);
                    return db.insert(
                            "care_records",
                            map(
                                    "customerId",
                                    customer,
                                    "itemId",
                                    item,
                                    "serviceId",
                                    service.get("id"),
                                    "nursingTime",
                                    time.toString(),
                                    "nursingContent",
                                    data.get("nursingContent"),
                                    "nursingCount",
                                    number(data.get("nursingCount")),
                                    "userId",
                                    user.get("id")));
                });
    }

    /** 删除护理记录（已消耗的服务余量不回补）。 */
    public Object removeCare(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.delete("care_records", id);
                    return map("message", "已删除记录，已消耗服务余量保持不变");
                });
    }

    /** 统计今天的护理记录数（按当前用户权限范围）。 */
    long todayCareRecordCount(Map<String, Object> user) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        String start = today.toString(), end = today.plusDays(1).toString();
        if (AccountService.admin(user)) {
            return db.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ec_care_records WHERE nursing_time>=? AND nursing_time<?",
                    Long.class,
                    start,
                    end);
        }
        return db.jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM ec_care_records r JOIN ec_customers c ON c.id=r.customer_id
                WHERE c.user_id=? AND r.nursing_time>=? AND r.nursing_time<?
                """,
                Long.class,
                number(user.get("id")),
                start,
                end);
    }
}
