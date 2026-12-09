package com.neuedu.eldercare.dao;

import jakarta.annotation.PostConstruct;

import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;

/**
 * 数据库结构初始化：启动时创建全部业务表、唯一索引与增量迁移，并在空库时
 * 写入演示数据或引导创建管理员（数据写入委托 {@link DemoDataSeeder}）。
 */
@Component
public class SchemaInitializer {

    private final Database db;
    private final DemoDataSeeder seeder;

    public SchemaInitializer(Database db, DemoDataSeeder seeder) {
        this.db = db;
        this.seeder = seeder;
    }

    /** 启动初始化：建表 -> 唯一索引 -> 增量迁移 -> 空库时写入种子数据（幂等）。 */
    @PostConstruct
    public void initialize() {
        defineTables();
        migrateIntegrity();
        if (db.jdbc.queryForObject("SELECT COUNT(*) FROM ec_users", Long.class) == 0)
            db.mutate(
                    () -> {
                        if (db.demoEnabled) seeder.seed();
                        else seeder.bootstrapAdministrator();
                        return null;
                    });
    }

    /** 注册全部业务表（自增主键 + 字段清单）并执行建表与唯一索引。 */
    private void defineTables() {
        table("users", "username nickname passwordHash role sex email phoneNumber status", "", "");
        table(
                "customers",
                "customerName customerSex idcard roomNo buildingNo checkinDate expirationDate"
                    + " contactTel psychosomaticState attention birthday bloodType filepath status",
                "customerAge bedId userId levelId",
                "height weight");
        table("beds", "roomNo bedNo floor status remarks", "", "");
        table("bed_history", "startDate endDate bedDetails", "customerId bedId active", "");
        table(
                "care_items",
                "serialNumber nursingName message status executionCycle",
                "executionTimes",
                "servicePrice");
        table("care_levels", "levelName levelStatus", "", "");
        table("level_items", "", "levelId itemId", "");
        table("services", "buyTime maturityTime", "customerId itemId levelId nurseNumber", "");
        table(
                "care_records",
                "nursingTime nursingContent",
                "customerId itemId nursingCount userId serviceId",
                "");
        table(
                "outings",
                "outgoingReason outgoingTime expectedReturnTime actualReturnTime escorted relation"
                    + " escortedTel auditPerson auditTime remarks",
                "customerId auditStatus createdBy",
                "");
        table(
                "checkouts",
                "retreatTime retreatType retreatReason auditPerson auditTime remarks",
                "customerId auditStatus createdBy",
                "");
        table("foods", "foodName foodType foodImg", "isHalal", "price");
        table("meals", "weekDay taste", "foodId mealType", "");
        table("preferences", "preferences attention remark", "customerId", "");
        table(
                "pay_orders",
                "orderNo subject status tradeNo createdAt paidAt",
                "userId",
                "amount");
        // AI 膳食审查：LLM 给食品打的属性标签，与长者忌口标签（本地规则+LLM 抽取）
        table("food_tags", "tag", "foodId", "");
        table("diet_tags", "tag", "customerId", "");
        // AI 外出风控：评审结果落库留痕（评分、等级、AI 建议）
        table("outing_risks", "riskLevel aiSuggestion createdAt", "outingId", "riskScore");
        uniqueIndex("ec_username_idx", "users", "username");
        uniqueIndex("ec_service_idx", "services", "customer_id,item_id");
        uniqueIndex("ec_level_item_idx", "level_items", "level_id,item_id");
        uniqueIndex("ec_preference_idx", "preferences", "customer_id");
        uniqueIndex("ec_pay_order_no_idx", "pay_orders", "order_no");
        uniqueIndex("ec_item_serial_idx", "care_items", "serial_number");
        uniqueIndex("ec_food_tag_idx", "food_tags", "food_id,tag");
        uniqueIndex("ec_diet_tag_idx", "diet_tags", "customer_id,tag");
        uniqueIndex("ec_outing_risk_idx", "outing_risks", "outing_id");
    }

    /** 注册一张业务表：根据字段清单生成建表语句并执行（幂等，表已存在则跳过）。 */
    void table(String name, String textFields, String integerFields, String decimalFields) {
        LinkedHashMap<String, String> fields = new LinkedHashMap<>();
        for (String f : textFields.split(" ")) if (!f.isBlank()) fields.put(f, "VARCHAR(255)");
        for (String f : integerFields.split(" ")) if (!f.isBlank()) fields.put(f, "BIGINT");
        for (String f : decimalFields.split(" ")) if (!f.isBlank()) fields.put(f, "DECIMAL(12,2)");
        db.schema.put(name, fields);
        StringBuilder ddl =
                new StringBuilder("CREATE TABLE IF NOT EXISTS ec_")
                        .append(name)
                        .append(" (id BIGINT AUTO_INCREMENT PRIMARY KEY");
        fields.forEach((k, v) -> ddl.append(", ").append(Database.snake(k)).append(" ").append(v));
        ddl.append(")");
        db.jdbc.execute(ddl.toString());
    }

    /**
     * 增量迁移：创建迁移记录表与完整性锁表，安装查询索引和膳食唯一索引。
     *
     * <p>迁移是"加法式"的，保留历史数据；若膳食日历存在重复，则保留原数据并标记待处理，
     * 不自动去重。
     */
    public void migrateIntegrity() {
        db.jdbc.execute(
                "CREATE TABLE IF NOT EXISTS ec_schema_migrations (version VARCHAR(64) PRIMARY KEY,"
                    + " description VARCHAR(255), status VARCHAR(32), details VARCHAR(2000),"
                    + " applied_at VARCHAR(64))");
        db.jdbc.execute(
                "CREATE TABLE IF NOT EXISTS ec_integrity_locks (resource_name VARCHAR(64) PRIMARY"
                    + " KEY)");
        if (db.jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ec_integrity_locks WHERE"
                            + " resource_name='meal_schedule'",
                        Long.class)
                == 0)
            db.jdbc.update("INSERT INTO ec_integrity_locks(resource_name) VALUES ('meal_schedule')");
        index("ec_customer_caregiver_idx", "customers", "user_id,status", false);
        index("ec_history_bed_active_idx", "bed_history", "bed_id,active", false);
        index("ec_history_customer_active_idx", "bed_history", "customer_id,active", false);
        index("ec_care_customer_time_idx", "care_records", "customer_id,nursing_time", false);
        index("ec_care_time_idx", "care_records", "nursing_time", false);
        index("ec_outing_customer_audit_idx", "outings", "customer_id,audit_status", false);
        index("ec_checkout_customer_audit_idx", "checkouts", "customer_id,audit_status", false);
        migration(
                "001_lookup_indexes",
                "业务查询索引",
                "APPLIED",
                "Additive indexes; existing records preserved");
        db.mutate(
                () -> {
                    db.lockMealSchedule();
                    long conflicts =
                            db.jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM (SELECT week_day,meal_type,food_id FROM"
                                        + " ec_meals GROUP BY week_day,meal_type,food_id HAVING"
                                        + " COUNT(*)>1) duplicate_keys",
                                    Long.class);
                    if (conflicts == 0) {
                        uniqueIndex("ec_meal_slot_food_idx", "meals", "week_day,meal_type,food_id");
                        migration(
                                "002_unique_meal_schedule",
                                "同日同餐食品不重复",
                                "APPLIED",
                                "Unique index installed; writes also use transactional schedule"
                                    + " lock");
                    } else {
                        migration(
                                "002_unique_meal_schedule",
                                "同日同餐食品不重复",
                                "PENDING_REVIEW",
                                "Preserved "
                                        + conflicts
                                        + " legacy duplicate groups; new conflicting writes"
                                        + " rejected under database lock. Resolve duplicates"
                                        + " explicitly, then restart to install index.");
                        System.getLogger(Database.class.getName())
                                .log(
                                        System.Logger.Level.WARNING,
                                        "膳食日历存在 {0} 组历史重复，已保留原数据。新重复安排会被拦截；处理后重启可自动安装唯一索引。",
                                        conflicts);
                    }
                    return null;
                });
    }

    /** 记录（或更新）一条 schema 迁移信息。 */
    void migration(String version, String description, String status, String details) {
        if (db.jdbc.update(
                        "UPDATE ec_schema_migrations SET"
                            + " description=?,status=?,details=?,applied_at=? WHERE version=?",
                        description,
                        status,
                        details,
                        LocalDateTime.now().toString(),
                        version)
                == 0)
            db.jdbc.update(
                    "INSERT INTO"
                        + " ec_schema_migrations(version,description,status,details,applied_at)"
                        + " VALUES (?,?,?,?,?)",
                    version,
                    description,
                    status,
                    details,
                    LocalDateTime.now().toString());
    }

    /** 创建唯一索引（幂等）。 */
    void uniqueIndex(String name, String table, String columns) {
        index(name, table, columns, true);
    }

    /** 创建索引（可选唯一）。先通过数据库元数据判断是否已存在，避免重复创建报错。 */
    void index(String name, String table, String columns, boolean unique) {
        Boolean exists =
                db.jdbc.execute(
                        (org.springframework.jdbc.core.ConnectionCallback<Boolean>)
                                connection -> {
                                    try (var indexes =
                                            connection
                                                    .getMetaData()
                                                    .getIndexInfo(
                                                            connection.getCatalog(),
                                                            null,
                                                            "ec_" + table,
                                                            false,
                                                            false)) {
                                        while (indexes.next())
                                            if (name.equalsIgnoreCase(
                                                    indexes.getString("INDEX_NAME"))) return true;
                                        return false;
                                    }
                                });
        if (!Boolean.TRUE.equals(exists))
            db.jdbc.execute(
                    "CREATE "
                            + (unique ? "UNIQUE " : "")
                            + "INDEX "
                            + name
                            + " ON ec_"
                            + table
                            + "("
                            + columns
                            + ")");
    }
}
