package com.neuedu.eldercare;

import static com.neuedu.eldercare.Database.*;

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

    final Database db;
    private final AccountService accounts;
    private final CustomerService customers;
    private final CareService care;

    OverviewService(
            Database db, AccountService accounts, CustomerService customers, CareService care) {
        this.db = db;
        this.accounts = accounts;
        this.customers = customers;
        this.care = care;
    }

    /** 查询当前用户可见的全部业务数据（默认包含护理记录）。 */
    public Map<String, Object> state(Map<String, Object> user) {
        return state(user, true);
    }

    /** 查询业务状态快照，可选是否包含护理记录（首页大屏按需加载）。 */
    public Map<String, Object> state(Map<String, Object> user, boolean includeCareRecords) {
        Map<String, Object> state = new LinkedHashMap<>();
        List<Map<String, Object>> customers = db.all("customers");
        if (!AccountService.admin(user))
            customers =
                    customers.stream()
                            .filter(c -> number(c.get("userId")) == number(user.get("id")))
                            .toList();
        Set<Long> ids = new HashSet<>();
        for (var c : customers) ids.add(number(c.get("id")));
        state.put("customers", customers);
        state.put("beds", db.all("beds"));
        state.put("careItems", db.all("care_items"));
        state.put("careLevels", this.customers.levels());
        for (String[] entry :
                new String[][] {
                    {"bedHistory", "bed_history"},
                    {"services", "services"},
                    {"careRecords", "care_records"},
                    {"outings", "outings"},
                    {"checkouts", "checkouts"},
                    {"preferences", "preferences"}
                }) {
            if (!includeCareRecords && entry[0].equals("careRecords")) continue;
            var rows = db.all(entry[1]);
            state.put(
                    entry[0],
                    AccountService.admin(user)
                            ? rows
                            : rows.stream()
                                    .filter(r -> ids.contains(number(r.get("customerId"))))
                                    .toList());
        }
        if (!includeCareRecords)
            state.put("todayCareRecordCount", care.todayCareRecordCount(user));
        state.put(
                "users",
                db.all("users").stream()
                        .filter(u -> AccountService.admin(user) || number(u.get("id")) == number(user.get("id")))
                        .map(accounts::safeUser)
                        .toList());
        state.put("foods", db.all("foods"));
        state.put("meals", db.all("meals"));
        return state;
    }
}
