package com.neuedu.eldercare.customer.service;

import static com.neuedu.eldercare.customer.dao.Database.*;
import static com.neuedu.eldercare.customer.service.Validations.*;

import com.neuedu.eldercare.customer.ApiException;
import com.neuedu.eldercare.customer.dao.BedDao;
import com.neuedu.eldercare.customer.dao.CareItemDao;
import com.neuedu.eldercare.customer.dao.CareLevelDao;
import com.neuedu.eldercare.customer.dao.CareRecordDao;
import com.neuedu.eldercare.customer.dao.Database;
import com.neuedu.eldercare.customer.dao.ServiceDao;

import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * 护理服务域：负责护理服务的购买、续费、移除，以及日常护理记录的录入与删除。
 *
 * <p>护理记录的写入会原子扣减服务余量（{@link ServiceDao#consume}），
 * 任何一步校验失败都会随事务整体回滚，保证余量与记录始终一致。
 */
@Service
public class CareService {

    private final Database db;
    private final CustomerService customers;
    private final CareItemDao careItems;
    private final CareLevelDao careLevels;
    private final ServiceDao services;
    private final BedDao beds;
    private final CareRecordDao careRecords;

    public CareService(Database db, CustomerService customers) {
        this.db = db;
        this.customers = customers;
        this.careItems = new CareItemDao(db);
        this.careLevels = new CareLevelDao(db);
        this.services = new ServiceDao(db);
        this.beds = new BedDao(db);
        this.careRecords = new CareRecordDao(db);
    }

    /** 购买护理服务（单个或批量）。 */
    public Object purchase(Map<String, Object> user, Map<String, Object> data, boolean batch) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    long customer = number(data.get("customerId"));
                    var c = customers.activeCustomer(user, customer);
                    if (!batch) return purchaseOne(c, data);
                    require(data.get("itemIds") instanceof Collection<?>, "请选择护理项目");
                    List<Map<String, Object>> results = new ArrayList<>();
                    for (Object item : (Collection<?>) data.get("itemIds")) {
                        Map<String, Object> m = new LinkedHashMap<>(data);
                        m.put("itemId", item);
                        results.add(purchaseOne(c, m));
                    }
                    require(!results.isEmpty(), "请选择至少一个护理项目");
                    return results;
                });
    }

    /** 购买单个护理服务：校验项目状态、有效期与级别归属。 */
    private Map<String, Object> purchaseOne(Map<String, Object> c, Map<String, Object> m) {
        long customer = number(c.get("id"));
        long item = number(m.get("itemId"));
        var project = careItems.byId(item);
        require("启用".equals(project.get("status")), "该护理项目已停用");
        positive(m.get("nurseNumber"), "购买数量");
        dates(m, "buyTime", "maturityTime");
        require(!date(m.get("maturityTime"), "到期日期").isBefore(LocalDate.now()), "到期日期不能早于今天");
        if (services.byCustomerAndItem(customer, item).isPresent())
            throw new ApiException(409, "已购买该项目，请使用续费功能");
        long level = number(m.get("levelId"));
        if (level > 0) {
            require(number(c.get("levelId")) == level, "级别与客户护理级别不一致");
            require(careLevels.linkExists(level, item), "项目不属于该护理级别");
        }
        return services.insert(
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
                    customers.activeCustomer(user, number(services.byId(id).get("customerId")));
                    db.lockRow("services", id);
                    var s = services.byId(id);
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
                    return services.update(
                            id,
                            map("nurseNumber", remaining, "maturityTime", end.toString()));
                });
    }

    /** 移除客户已购买的护理服务。 */
    public Object removeService(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    long customer = number(services.byId(id).get("customerId"));
                    db.lockRow("customers", customer);
                    services.delete(id);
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
                    var bed = beds.byId(number(c.get("bedId")));
                    require(!"外出".equals(bed.get("status")), "客户外出期间不可录入护理");
                    long item = number(data.get("itemId"));
                    Map<String, Object> service;
                    if (number(data.get("serviceId")) > 0) {
                        service = services.byId(number(data.get("serviceId")));
                        if (item == 0) item = number(service.get("itemId"));
                    } else {
                        long finalItem = item;
                        service =
                                services.byCustomerAndItem(customer, finalItem)
                                        .orElseThrow(
                                                () ->
                                                        new ApiException(
                                                                400, "该客户尚未购买此护理服务"));
                    }
                    require(
                            number(service.get("customerId")) == customer
                                    && number(service.get("itemId")) == item,
                            "护理服务与客户、项目不匹配");
                    require("启用".equals(careItems.byId(item).get("status")), "护理项目已停用");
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
                    services.consume(
                            number(service.get("id")),
                            customer,
                            item,
                            number(data.get("nursingCount")),
                            careDay);
                    return careRecords.insert(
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
                    careRecords.delete(id);
                    return map("message", "已删除记录，已消耗服务余量保持不变");
                });
    }
}
