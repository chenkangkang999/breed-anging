package com.neuedu.eldercare.approval.service;

import static com.neuedu.eldercare.approval.dao.Database.*;
import static com.neuedu.eldercare.approval.service.Validations.*;

import com.neuedu.eldercare.approval.dao.CareItemDao;
import com.neuedu.eldercare.approval.dao.CareLevelDao;
import com.neuedu.eldercare.approval.dao.CustomerDao;
import com.neuedu.eldercare.approval.dao.Database;
import com.neuedu.eldercare.approval.dao.ServiceDao;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 护理基础资料服务：负责护理项目与护理级别（含级别-项目关联）的增删改查（仅管理员）。
 *
 * <p>删除护理项目前会检查是否被客户服务或级别引用，删除护理级别前会检查
 * 是否仍有客户使用，引用未清空时拒绝删除，保证基础资料不被"悬空引用"。
 */
@Service
public class CatalogService {

    private final Database db;
    private final CareItemDao items;
    private final CareLevelDao levels;
    private final CustomerDao customers;
    private final ServiceDao services;

    public CatalogService(Database db) {
        this.db = db;
        this.items = new CareItemDao(db);
        this.levels = new CareLevelDao(db);
        this.customers = new CustomerDao(db);
        this.services = new ServiceDao(db);
    }

    // ---------- 护理项目 ----------

    /** 新增护理项目。 */
    public Object createCareItem(Map<String, Object> user, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    Map<String, Object> m = new LinkedHashMap<>(data);
                    validateItem(m, null);
                    return items.insert(m);
                });
    }

    /** 修改护理项目。 */
    public Object updateCareItem(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("care_items", id);
                    Map<String, Object> m = new LinkedHashMap<>(items.byId(id));
                    m.putAll(data);
                    m.remove("id");
                    validateItem(m, id);
                    return items.update(id, m);
                });
    }

    /** 删除护理项目：仍被客户服务或级别引用的项目不能删除。 */
    public Object deleteCareItem(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("care_items", id);
                    items.byId(id);
                    require(services.byItem(id).isEmpty(), "该项目仍有客户服务，请先移除服务");
                    levels.deleteLinksByItem(id);
                    items.delete(id);
                    return map("message", "已删除");
                });
    }

    /** 校验护理项目字段：编号、名称、价格为必填，编号全局唯一。 */
    private void validateItem(Map<String, Object> m, Long id) {
        required(m, "serialNumber", "nursingName", "servicePrice");
        m.putIfAbsent("status", "启用");
        m.putIfAbsent("executionCycle", "每日");
        m.putIfAbsent("executionTimes", 1);
        oneOf(m.get("status"), "项目状态", "启用", "停用");
        positive(m.get("executionTimes"), "执行次数");
        decimal(m.get("servicePrice"), "价格");
        require(
                items.bySerialNumber(text(m.get("serialNumber"))).stream()
                        .noneMatch(r -> id == null || number(r.get("id")) != id),
                "护理编号已存在");
    }

    // ---------- 护理级别 ----------

    /** 新增护理级别及其关联的护理项目。 */
    public Object createLevel(Map<String, Object> user, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    Map<String, Object> m = new LinkedHashMap<>(data);
                    return saveLevel(null, m);
                });
    }

    /** 修改护理级别及其关联的护理项目。 */
    public Object updateLevel(Map<String, Object> user, long id, Map<String, Object> data) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("care_levels", id);
                    Map<String, Object> m = new LinkedHashMap<>(levels.byId(id));
                    m.putAll(data);
                    m.remove("id");
                    return saveLevel(id, m);
                });
    }

    /** 删除护理级别：仍有客户使用的级别不能删除。 */
    public Object deleteLevel(Map<String, Object> user, long id) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("care_levels", id);
                    levels.byId(id);
                    require(
                            customers.byLevel(id).isEmpty(),
                            "该级别仍有客户使用，请先调整客户护理级别");
                    levels.deleteLinksByLevel(id);
                    levels.delete(id);
                    return map("message", "已删除");
                });
    }

    /** 新增或修改护理级别，并同步其包含的护理项目关联（level_items）。 */
    private Map<String, Object> saveLevel(Long id, Map<String, Object> m) {
        required(m, "levelName");
        m.putIfAbsent("levelStatus", "启用");
        oneOf(m.get("levelStatus"), "级别状态", "启用", "停用");
        List<Long> items = new ArrayList<>();
        if (m.containsKey("itemIds")) {
            require(m.get("itemIds") instanceof Collection<?>, "itemIds应为数组");
            for (Object v : (Collection<?>) m.get("itemIds")) {
                long item = number(v);
                this.items.byId(item);
                if (!items.contains(item)) items.add(item);
            }
        }
        var level = id == null ? levels.insert(m) : levels.update(id, m);
        long levelId = number(level.get("id"));
        if (m.containsKey("itemIds")) {
            levels.deleteLinksByLevel(levelId);
            for (long item : items) levels.insertLink(levelId, item);
        }
        return levels.levels().stream()
                .filter(l -> number(l.get("id")) == levelId)
                .findFirst()
                .orElseThrow();
    }
}
