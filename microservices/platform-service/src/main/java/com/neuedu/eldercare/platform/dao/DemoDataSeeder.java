package com.neuedu.eldercare.platform.dao;

import static com.neuedu.eldercare.platform.dao.Database.map;
import static com.neuedu.eldercare.platform.dao.Database.number;
import static com.neuedu.eldercare.platform.dao.Database.text;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/**
 * 演示数据初始化：在空库上写入演示账号、床位、护理项目、护理级别、客户、
 * 服务、护理记录、外出 / 退住申请与膳食安排；非演示模式下仅引导创建系统管理员。
 */
@Component
public class DemoDataSeeder {

    private final Database db;
    private final BCryptPasswordEncoder passwords;

    public DemoDataSeeder(Database db, BCryptPasswordEncoder passwords) {
        this.db = db;
        this.passwords = passwords;
    }

    /** 非演示模式首次启动：按配置创建系统管理员账号并初始化床位。 */
    void bootstrapAdministrator() {
        String username = text(db.bootstrapUsername),
                password = db.bootstrapPassword == null ? "" : db.bootstrapPassword;
        if (!username.matches("[a-zA-Z0-9_-]{3,30}"))
            throw new IllegalStateException(
                    "非演示模式首次启动必须设置 ELDERCARE_ADMIN_USERNAME（3至30位字母、数字或下划线）");
        if (password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72
                || Set.of("Admin@123", "Care@123").contains(password)
                || password.equals(username))
            throw new IllegalStateException(
                    "非演示模式首次启动必须设置 ELDERCARE_ADMIN_PASSWORD（至少12个字符，UTF-8编码不超过72字节，不能使用演示密码或账号本身）");
        db.insert(
                "users",
                map(
                        "username",
                        username,
                        "nickname",
                        "系统管理员",
                        "passwordHash",
                        passwords.encode(password),
                        "role",
                        "ADMIN",
                        "sex",
                        "",
                        "email",
                        "",
                        "phoneNumber",
                        "",
                        "status",
                        "启用"));
        seedBeds();
    }

    /** 初始化演示床位：3 层 × 4 间 × 2 床，共 24 张。 */
    void seedBeds() {
        if (db.jdbc.queryForObject("SELECT COUNT(*) FROM ec_beds", Long.class) > 0) return;
        for (int floor = 1; floor <= 3; floor++)
            for (int room = 1; room <= 4; room++)
                for (int b = 1; b <= 2; b++)
                    db.insert(
                            "beds",
                            map(
                                    "roomNo",
                                    floor + "0" + room,
                                    "bedNo",
                                    floor + "0" + room + "-" + String.format("%02d", b),
                                    "floor",
                                    floor + "F",
                                    "status",
                                    "空闲",
                                    "remarks",
                                    b == 1 ? "临窗 · 向阳" : "静谧 · 园景"));
    }

    /**
     * 写入演示数据：账号、床位、护理项目、护理级别、客户、服务、护理记录、
     * 外出 / 退住申请与膳食安排，用于展示系统完整功能。
     */
    void seed() {
        db.insert(
                "users",
                map(
                        "username",
                        "admin",
                        "nickname",
                        "林知夏",
                        "passwordHash",
                        passwords.encode("Admin@123"),
                        "role",
                        "ADMIN",
                        "sex",
                        "女",
                        "email",
                        "admin@eldercare.local",
                        "phoneNumber",
                        "13800000001",
                        "status",
                        "启用"));
        db.insert(
                "users",
                map(
                        "username",
                        "care",
                        "nickname",
                        "陈雨晴",
                        "passwordHash",
                        passwords.encode("Care@123"),
                        "role",
                        "CARE",
                        "sex",
                        "女",
                        "email",
                        "care@eldercare.local",
                        "phoneNumber",
                        "13800000002",
                        "status",
                        "启用"));
        db.insert(
                "users",
                map(
                        "username",
                        "care02",
                        "nickname",
                        "周明远",
                        "passwordHash",
                        passwords.encode("Care@123"),
                        "role",
                        "CARE",
                        "sex",
                        "男",
                        "email",
                        "care02@eldercare.local",
                        "phoneNumber",
                        "13800000003",
                        "status",
                        "启用"));
        db.insert(
                "users",
                map(
                        "username",
                        "care03",
                        "nickname",
                        "杨舒宁",
                        "passwordHash",
                        passwords.encode("Care@123"),
                        "role",
                        "CARE",
                        "sex",
                        "女",
                        "email",
                        "care03@eldercare.local",
                        "phoneNumber",
                        "13800000004",
                        "status",
                        "启用"));
        seedBeds();
        String[] names = {
            "晨间生活照料", "血压健康监测", "康复步行训练", "协助沐浴", "营养进食照护", "睡前健康巡护", "口腔清洁护理", "陪伴心理关怀"
        };
        double[] prices = {20, 12, 35, 40, 25, 15, 10, 30};
        for (int i = 0; i < names.length; i++)
            db.insert(
                    "care_items",
                    map(
                            "serialNumber",
                            "HL" + String.format("%03d", i + 1),
                            "nursingName",
                            names[i],
                            "servicePrice",
                            prices[i],
                            "message",
                            new String[] {
                                        "起居整理、穿衣及仪容照护",
                                        "记录每日血压，关注身体变化",
                                        "在安全陪同下完成步行康复",
                                        "按个人情况提供安全沐浴服务",
                                        "提供进食协助与营养观察",
                                        "晚间状态巡查与舒适照护",
                                        "协助完成口腔卫生清洁",
                                        "倾听交流，陪伴日常生活"
                                    }
                                    [i],
                            "status",
                            "启用",
                            "executionCycle",
                            i == 3 ? "每周" : "每日",
                            "executionTimes",
                            i == 1 ? 2 : 1));
        String[] levels = {"自理照护", "半自理照护", "全程照护"};
        for (int i = 0; i < levels.length; i++) {
            db.insert("care_levels", map("levelName", levels[i], "levelStatus", "启用"));
            for (long item : new long[][] {{2, 6, 8}, {1, 2, 3, 6}, {1, 2, 4, 5, 6, 7}}[i])
                db.insert("level_items", map("levelId", i + 1, "itemId", item));
        }
        LocalDate today = LocalDate.now();
        String[] customerNames = {
            "张建国", "李淑珍", "王德明", "赵秀兰", "刘志远", "陈桂芳", "周文华", "吴佩兰", "郑国安", "孙静宜", "许德海", "林月英"
        };
        for (int i = 0; i < customerNames.length; i++) {
            long bed = i + 1, user = 2 + i % 3, level = 1 + i % 3;
            LocalDate start = today.minusDays(20 + i * 7);
            Map<String, Object> b = db.get("beds", bed);
            db.insert(
                    "customers",
                    map(
                            "customerName",
                            customerNames[i],
                            "customerAge",
                            68 + i % 13,
                            "customerSex",
                            i % 2 == 0 ? "男" : "女",
                            "idcard",
                            "320102195001" + String.format("%06d", 1000 + i),
                            "roomNo",
                            b.get("roomNo"),
                            "buildingNo",
                            "颐养一号楼",
                            "checkinDate",
                            start.toString(),
                            "expirationDate",
                            today.plusMonths(8 + i % 4).toString(),
                            "contactTel",
                            "1390000" + String.format("%04d", 1000 + i),
                            "bedId",
                            bed,
                            "psychosomaticState",
                            i % 3 == 0 ? "生活自理，精神良好" : "状态平稳，需日常照护",
                            "attention",
                            i % 3 == 1 ? "注意低盐饮食，定时监测血压" : "按护理计划温和陪护",
                            "birthday",
                            "1950-06-15",
                            "height",
                            i % 2 == 0 ? 172 : 160,
                            "weight",
                            i % 2 == 0 ? 68 : 55,
                            "bloodType",
                            i % 2 == 0 ? "A" : "O",
                            "filepath",
                            "",
                            "userId",
                            user,
                            "levelId",
                            level,
                            "status",
                            "在住"));
            db.update("beds", bed, map("status", "有人"));
            db.insert(
                    "bed_history",
                    map(
                            "customerId",
                            i + 1,
                            "bedId",
                            bed,
                            "startDate",
                            start.toString(),
                            "endDate",
                            today.plusMonths(8 + i % 4).toString(),
                            "bedDetails",
                            "首次入住 · " + b.get("bedNo"),
                            "active",
                            1));
            for (var relation : db.all("level_items"))
                if (number(relation.get("levelId")) == level)
                    db.insert(
                            "services",
                            map(
                                    "customerId",
                                    i + 1,
                                    "itemId",
                                    relation.get("itemId"),
                                    "levelId",
                                    level,
                                    "nurseNumber",
                                    i == 0 ? 8 : 30 + i * 2,
                                    "buyTime",
                                    start.toString(),
                                    "maturityTime",
                                    i == 0
                                            ? today.plusDays(6).toString()
                                            : today.plusMonths(3).toString()));
            db.insert(
                    "preferences",
                    map(
                            "customerId",
                            i + 1,
                            "preferences",
                            i == 1 ? "清真饮食，不吃猪肉" : i % 2 == 0 ? "清淡、软食" : "少盐、温热",
                            "attention",
                            i % 3 == 1 ? "低糖，避免坚硬食物" : "均衡营养，适量水果",
                            "remark",
                            "家属已确认饮食偏好"));
        }
        for (int i = 0; i < 15; i++) {
            long cust = 1 + i % 6;
            var svc =
                    db.all("services").stream()
                            .filter(s -> number(s.get("customerId")) == cust)
                            .findFirst()
                            .orElseThrow();
            db.insert(
                    "care_records",
                    map(
                            "customerId",
                            cust,
                            "itemId",
                            svc.get("itemId"),
                            "nursingTime",
                            today.minusDays(i / 5).toString()
                                    + "T"
                                    + String.format("%02d", 8 + i % 5)
                                    + ":00",
                            "nursingContent",
                            new String[] {
                                        "按计划完成护理，长者状态平稳。", "已完成健康监测，记录结果并与长者交流。", "护理完成，长者配合良好，无不适。"
                                    }
                                    [i % 3],
                            "nursingCount",
                            1,
                            "userId",
                            db.get("customers", cust).get("userId"),
                            "serviceId",
                            svc.get("id")));
            db.update(
                    "services",
                    number(svc.get("id")),
                    map("nurseNumber", number(svc.get("nurseNumber")) - 1));
        }
        db.insert(
                "outings",
                map(
                        "customerId",
                        2,
                        "outgoingReason",
                        "家属陪同复诊",
                        "outgoingTime",
                        today.toString(),
                        "expectedReturnTime",
                        today.plusDays(1).toString(),
                        "actualReturnTime",
                        null,
                        "escorted",
                        "李女士",
                        "relation",
                        "女儿",
                        "escortedTel",
                        "13912345678",
                        "auditStatus",
                        1,
                        "auditPerson",
                        "林知夏",
                        "auditTime",
                        today.toString(),
                        "remarks",
                        "家属已确认陪同",
                        "createdBy",
                        3));
        db.update("beds", 2, map("status", "外出"));
        db.insert(
                "outings",
                map(
                        "customerId",
                        1,
                        "outgoingReason",
                        "与家人团聚",
                        "outgoingTime",
                        today.plusDays(1).toString(),
                        "expectedReturnTime",
                        today.plusDays(2).toString(),
                        "escorted",
                        "张先生",
                        "relation",
                        "儿子",
                        "escortedTel",
                        "13987654321",
                        "auditStatus",
                        0,
                        "remarks",
                        "晚餐前返回",
                        "createdBy",
                        2));
        db.insert(
                "checkouts",
                map(
                        "customerId",
                        4,
                        "retreatTime",
                        today.plusDays(7).toString(),
                        "retreatType",
                        "正常退住",
                        "retreatReason",
                        "计划回家由家人照护",
                        "auditStatus",
                        0,
                        "remarks",
                        "与家属核对退住事项",
                        "createdBy",
                        2));
        String[] foods = {
            "山药小米粥", "清蒸鲈鱼", "时蔬豆腐羹", "燕麦牛奶", "香菇鸡肉饭", "南瓜蒸蛋", "红枣银耳羹", "青菜肉末面", "清炒西兰花", "番茄蛋花汤", "红烧肉"
        };
        for (int i = 0; i < foods.length; i++)
            db.insert(
                    "foods",
                    map(
                            "foodName",
                            foods[i],
                            "foodType",
                            i % 3 == 0 ? "主食" : i % 3 == 1 ? "荤菜" : "素菜",
                            "price",
                            8 + i * 2,
                            "isHalal",
                            i == 1 ? 1 : 0,
                            "foodImg",
                            ""));
        String[] days = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        for (int day = 0; day < 7; day++)
            for (int meal = 1; meal <= 3; meal++)
                for (int dish = 0; dish < 2; dish++)
                    db.insert(
                            "meals",
                            map(
                                    "weekDay",
                                    days[day],
                                    "foodId",
                                    1 + (day + meal * 2 + dish) % foods.length,
                                    "mealType",
                                    meal,
                                    "taste",
                                    dish == 0 ? "少盐" : "清淡"));
    }
}
