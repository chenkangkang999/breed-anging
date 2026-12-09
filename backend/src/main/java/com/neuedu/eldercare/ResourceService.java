package com.neuedu.eldercare;

import static com.neuedu.eldercare.Database.*;
import static com.neuedu.eldercare.Validations.*;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 资源调度服务：提供 REST 资源的通用增删改入口，并按资源类型分派到对应业务服务。
 *
 * <p>资源名与表名的映射由 {@link #resources} 白名单控制，请求中的资源名绝不直接拼接
 * 进 SQL；每个资源的新增 / 修改 / 删除各有专属的校验与级联清理规则。
 */
@Service
public class ResourceService {

    final Database db;
    private final AccountService accounts;
    private final CustomerService customers;

    /** API 资源名 -> 数据库表名 的映射白名单。 */
    final Map<String, String> resources =
            Map.of(
                    "customers",
                    "customers",
                    "care-items",
                    "care_items",
                    "care-levels",
                    "care_levels",
                    "users",
                    "users",
                    "foods",
                    "foods",
                    "meals",
                    "meals",
                    "preferences",
                    "preferences");

    ResourceService(Database db, AccountService accounts, CustomerService customers) {
        this.db = db;
        this.accounts = accounts;
        this.customers = customers;
    }

    /** 把 API 资源名转换为数据库表名，未知资源返回 404。 */
    String table(String resource) {
        String table = resources.get(resource);
        if (table == null) throw new ApiException(404, "接口不存在");
        return table;
    }

    /** 通用新增接口：按资源类型分派到具体的新增逻辑（仅管理员）。 */
    public Object create(Map<String, Object> user, String resource, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    String table = table(resource);
                    Map<String, Object> m = new LinkedHashMap<>(data);
                    return switch (table) {
                        case "customers" -> customers.createCustomer(m);
                        case "users" -> accounts.safeUser(accounts.saveUser(user, null, m));
                        case "care_levels" -> customers.saveLevel(null, m);
                        default -> {
                            validateSimple(table, m, null);
                            yield db.insert(table, m);
                        }
                    };
                });
    }

    /** 通用修改接口：按资源类型分派到具体的修改逻辑（仅管理员）。 */
    public Object update(
            Map<String, Object> user, String resource, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    String table = table(resource);
                    if (table.equals("meals")) db.lockMealSchedule();
                    db.lockRow(table, id);
                    var old = db.get(table, id);
                    Map<String, Object> m = new LinkedHashMap<>(old);
                    m.putAll(data);
                    m.remove("id");
                    return switch (table) {
                        case "customers" -> customers.updateCustomer(id, m, data);
                        case "users" -> accounts.updateUser(user, id, m);
                        case "care_levels" -> customers.saveLevel(id, m);
                        default -> {
                            validateSimple(table, m, id);
                            yield db.update(table, id, m);
                        }
                    };
                });
    }

    /** 通用删除接口：按资源类型执行级联清理后删除（仅管理员）。 */
    public Object delete(Map<String, Object> user, String resource, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    String table = table(resource);
                    if (table.equals("meals") || table.equals("foods")) db.lockMealSchedule();
                    db.lockRow(table, id);
                    db.get(table, id);
                    switch (table) {
                        case "customers" -> {
                            customers.releaseBed(id);
                            for (String child :
                                    List.of(
                                            "bed_history",
                                            "services",
                                            "care_records",
                                            "outings",
                                            "checkouts",
                                            "preferences"))
                                for (var r : db.findBy(child, "customerId", id))
                                    db.delete(child, number(r.get("id")));
                        }
                        case "users" -> {
                            require(number(user.get("id")) != id, "不能删除当前登录用户");
                            require(
                                    db.all("customers").stream()
                                            .noneMatch(c -> number(c.get("userId")) == id),
                                    "请先移除该管家服务的客户");
                            accounts.revokeSessionsAfterCommit(id);
                        }
                        case "care_items" -> {
                            require(
                                    db.all("services").stream()
                                            .noneMatch(s -> number(s.get("itemId")) == id),
                                    "该项目仍有客户服务，请先移除服务");
                            for (var r : db.all("level_items"))
                                if (number(r.get("itemId")) == id)
                                    db.delete("level_items", number(r.get("id")));
                        }
                        case "care_levels" -> {
                            require(
                                    db.all("customers").stream()
                                            .noneMatch(c -> number(c.get("levelId")) == id),
                                    "该级别仍有客户使用，请先调整客户护理级别");
                            for (var r : db.all("level_items"))
                                if (number(r.get("levelId")) == id)
                                    db.delete("level_items", number(r.get("id")));
                        }
                        case "foods" -> {
                            require(
                                    db.all("meals").stream()
                                            .noneMatch(m -> number(m.get("foodId")) == id),
                                    "食品已加入膳食日历，请先移除关联安排");
                        }
                    }
                    db.delete(table, id);
                    return map("message", "已删除");
                });
    }

    /** 校验通用资源（护理项目 / 食品 / 膳食 / 偏好）的字段。 */
    void validateSimple(String table, Map<String, Object> m, Long id) {
        switch (table) {
            case "care_items" -> {
                required(m, "serialNumber", "nursingName", "servicePrice");
                m.putIfAbsent("status", "启用");
                m.putIfAbsent("executionCycle", "每日");
                m.putIfAbsent("executionTimes", 1);
                oneOf(m.get("status"), "项目状态", "启用", "停用");
                positive(m.get("executionTimes"), "执行次数");
                decimal(m.get("servicePrice"), "价格");
                require(
                        db.all("care_items").stream()
                                .noneMatch(
                                        r ->
                                                (id == null || number(r.get("id")) != id)
                                                        && text(r.get("serialNumber"))
                                                                .equals(
                                                                        text(
                                                                                m.get(
                                                                                        "serialNumber")))),
                        "护理编号已存在");
            }
            case "foods" -> {
                required(m, "foodName", "foodType", "price");
                decimal(m.get("price"), "价格");
                m.putIfAbsent("isHalal", 0);
                require(
                        number(m.get("isHalal")) == 0 || number(m.get("isHalal")) == 1,
                        "清真标记应为0或1");
            }
            case "meals" -> {
                required(m, "weekDay", "foodId", "mealType");
                oneOf(m.get("weekDay"), "星期", "周一", "周二", "周三", "周四", "周五", "周六", "周日");
                require(
                        number(m.get("mealType")) >= 1 && number(m.get("mealType")) <= 3,
                        "餐次应为1、2或3");
                db.get("foods", number(m.get("foodId")));
            }
            case "preferences" -> {
                positive(m.get("customerId"), "客户");
                db.get("customers", number(m.get("customerId")));
                require(
                        db.all("preferences").stream()
                                .noneMatch(
                                        r ->
                                                (id == null || number(r.get("id")) != id)
                                                        && number(r.get("customerId"))
                                                                == number(m.get("customerId"))),
                        "该客户已有饮食偏好，请直接修改");
            }
        }
    }
}
