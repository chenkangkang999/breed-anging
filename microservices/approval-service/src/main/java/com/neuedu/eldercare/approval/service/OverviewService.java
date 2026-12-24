package com.neuedu.eldercare.approval.service;

import static com.neuedu.eldercare.approval.dao.Database.number;

import com.neuedu.eldercare.approval.dao.*;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 概览服务：聚合各业务域数据，为工作台首页提供一次性的状态快照。
 *
 * <p>健康管家只能看到自己负责客户的数据，管理员看到全部；
 * 首页大屏可按需排除护理记录明细，只取今日统计数，降低首屏加载量。
 */
@Service
public class OverviewService {

    private final AccountService accounts;
    private final UserDao users;
    private final CustomerDao customers;
    private final BedDao beds;
    private final CareItemDao careItems;
    private final CareLevelDao careLevels;
    private final BedHistoryDao histories;
    private final ServiceDao services;
    private final CareRecordDao careRecords;
    private final ApplicationDao applications;
    private final PreferenceDao preferences;
    private final FoodDao foods;
    private final MealDao meals;

    public OverviewService(Database db, AccountService accounts) {
        this.accounts = accounts;
        this.users = new UserDao(db);
        this.customers = new CustomerDao(db);
        this.beds = new BedDao(db);
        this.careItems = new CareItemDao(db);
        this.careLevels = new CareLevelDao(db);
        this.histories = new BedHistoryDao(db);
        this.services = new ServiceDao(db);
        this.careRecords = new CareRecordDao(db);
        this.applications = new ApplicationDao(db);
        this.preferences = new PreferenceDao(db);
        this.foods = new FoodDao(db);
        this.meals = new MealDao(db);
    }

    /** 查询当前用户可见的全部业务数据（默认包含护理记录）。 */
    public Map<String, Object> state(Map<String, Object> user) {
        return state(user, true);
    }

    /** 查询业务状态快照，可选是否包含护理记录（首页大屏按需加载）。 */
    public Map<String, Object> state(Map<String, Object> user, boolean includeCareRecords) {
        boolean admin = AccountService.admin(user);
        // 健康管家只看到自己负责的客户
        List<Map<String, Object>> visibleCustomers =
                admin
                        ? customers.all()
                        : customers.all().stream()
                                .filter(c -> number(c.get("userId")) == number(user.get("id")))
                                .toList();
        Set<Long> ids = new HashSet<>();
        for (var c : visibleCustomers) ids.add(number(c.get("id")));

        Map<String, Object> state = new LinkedHashMap<>();
        state.put("customers", visibleCustomers);
        state.put("beds", beds.all());
        state.put("careItems", careItems.all());
        state.put("careLevels", careLevels.levels());
        state.put("bedHistory", scoped(admin, ids, histories.all()));
        state.put("services", scoped(admin, ids, services.all()));
        if (includeCareRecords) {
            state.put("careRecords", scoped(admin, ids, careRecords.all()));
        } else {
            state.put(
                    "todayCareRecordCount",
                    admin
                            ? careRecords.countTodayForAdmin()
                            : careRecords.countTodayForCaregiver(number(user.get("id"))));
        }
        state.put("outings", scoped(admin, ids, applications.all("outings")));
        state.put("checkouts", scoped(admin, ids, applications.all("checkouts")));
        state.put("preferences", scoped(admin, ids, preferences.all()));
        state.put(
                "users",
                users.all().stream()
                        .filter(
                                u ->
                                        admin
                                                || number(u.get("id"))
                                                        == number(user.get("id")))
                        .map(accounts::safeUser)
                        .toList());
        state.put("foods", foods.all());
        state.put("meals", meals.all());
        return state;
    }

    /** 按客户权限范围过滤关联数据：管理员返回全部，管家仅返回自己客户的记录。 */
    private List<Map<String, Object>> scoped(
            boolean admin, Set<Long> customerIds, List<Map<String, Object>> rows) {
        return admin
                ? rows
                : rows.stream()
                        .filter(r -> customerIds.contains(number(r.get("customerId"))))
                        .toList();
    }
}
