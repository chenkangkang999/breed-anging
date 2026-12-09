package com.neuedu.eldercare;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Supplier;

/**
 * 数据访问层：统一封装 JDBC 操作，并提供表结构白名单、事务与行锁等完整性保障。
 *
 * <p>核心安全设计：所有 SQL 中的表名、列名都来自启动时注册的表结构元数据（{@link #schema}），
 * 从不直接拼接请求里的字段名，从而杜绝 SQL 注入。对外提供增删改查、条件查询、行锁、
 * 床位占用 / 释放、服务余量扣减、审批状态更新等原子操作。
 */
@Component
public class Database {
    final JdbcTemplate jdbc;
    final TransactionTemplate transactions;
    final Map<String, LinkedHashMap<String, String>> schema = new LinkedHashMap<>();
    final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    @Value("${eldercare.auth.demo-enabled:true}")
    boolean demoEnabled = true;

    @Value("${eldercare.bootstrap.admin-username:}")
    String bootstrapUsername = "";

    @Value("${eldercare.bootstrap.admin-password:}")
    String bootstrapPassword = "";

    Database(JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    /**
     * 注册一张业务表：根据字段清单生成建表语句并执行（幂等，表已存在则跳过）。
     *
     * @param name          表名（不含 ec_ 前缀）
     * @param textFields    文本字段（空格分隔），映射为 VARCHAR(255)
     * @param integerFields 整型字段，映射为 BIGINT
     * @param decimalFields 小数字段，映射为 DECIMAL(12,2)
     */
    void table(String name, String textFields, String integerFields, String decimalFields) {
        LinkedHashMap<String, String> fields = new LinkedHashMap<>();
        for (String f : textFields.split(" ")) if (!f.isBlank()) fields.put(f, "VARCHAR(255)");
        for (String f : integerFields.split(" ")) if (!f.isBlank()) fields.put(f, "BIGINT");
        for (String f : decimalFields.split(" ")) if (!f.isBlank()) fields.put(f, "DECIMAL(12,2)");
        schema.put(name, fields);
        StringBuilder ddl =
                new StringBuilder("CREATE TABLE IF NOT EXISTS ec_")
                        .append(name)
                        .append(" (id BIGINT AUTO_INCREMENT PRIMARY KEY");
        fields.forEach((k, v) -> ddl.append(", ").append(snake(k)).append(" ").append(v));
        ddl.append(")");
        jdbc.execute(ddl.toString());
    }

    /** 把驼峰命名转换为下划线命名，如 {@code customerName -> customer_name}。 */
    static String snake(String s) {
        return s.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    /** 启动时初始化：创建所有业务表与索引，空库时写入演示数据或引导创建管理员。 */
    @PostConstruct
    void initialize() {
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
        uniqueIndex("ec_username_idx", "users", "username");
        uniqueIndex("ec_service_idx", "services", "customer_id,item_id");
        uniqueIndex("ec_level_item_idx", "level_items", "level_id,item_id");
        uniqueIndex("ec_preference_idx", "preferences", "customer_id");
        uniqueIndex("ec_item_serial_idx", "care_items", "serial_number");
        migrateIntegrity();
        if (jdbc.queryForObject("SELECT COUNT(*) FROM ec_users", Long.class) == 0)
            mutate(
                    () -> {
                        if (demoEnabled) seed();
                        else bootstrapAdministrator();
                        return null;
                    });
    }

    /**
     * 增量迁移：创建迁移记录表与完整性锁表，安装查询索引和膳食唯一索引。
     *
     * <p>迁移是"加法式"的，保留历史数据；若膳食日历存在重复，则保留原数据并标记待处理，
     * 不自动去重。
     */
    void migrateIntegrity() {
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS ec_schema_migrations (version VARCHAR(64) PRIMARY KEY,"
                    + " description VARCHAR(255), status VARCHAR(32), details VARCHAR(2000),"
                    + " applied_at VARCHAR(64))");
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS ec_integrity_locks (resource_name VARCHAR(64) PRIMARY"
                    + " KEY)");
        if (jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ec_integrity_locks WHERE"
                            + " resource_name='meal_schedule'",
                        Long.class)
                == 0)
            jdbc.update("INSERT INTO ec_integrity_locks(resource_name) VALUES ('meal_schedule')");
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
        mutate(
                () -> {
                    lockMealSchedule();
                    long conflicts =
                            jdbc.queryForObject(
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
        if (jdbc.update(
                        "UPDATE ec_schema_migrations SET"
                            + " description=?,status=?,details=?,applied_at=? WHERE version=?",
                        description,
                        status,
                        details,
                        LocalDateTime.now().toString(),
                        version)
                == 0)
            jdbc.update(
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
                jdbc.execute(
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
            jdbc.execute(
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

    /** 在同一事务中执行写操作；synchronized 提供 JVM 内的串行化保护。 */
    public synchronized <T> T mutate(Supplier<T> action) {
        return transactions.execute(status -> action.get());
    }

    /** 校验当前必须处于事务中，否则抛异常（完整性保护要求）。 */
    void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Integrity guards require an active transaction");
    }

    /**
     * 对指定记录加数据库行锁（SELECT ... FOR UPDATE）。
     *
     * <p>与 JVM 内的 synchronized 不同，行锁可以协调多个应用实例之间的并发写入；
     * 记录不存在时返回 404。
     */
    void lockRow(String table, long id) {
        requireTransaction();
        if (!schema.containsKey(table)) throw new IllegalArgumentException("unknown table");
        if (jdbc.queryForList(
                        "SELECT id FROM ec_" + table + " WHERE id=? FOR UPDATE", Long.class, id)
                .isEmpty()) throw new ApiException(404, "记录不存在");
    }

    /** 锁定膳食日历的完整性锁，串行化膳食安排的并发写入。 */
    void lockMealSchedule() {
        requireTransaction();
        jdbc.queryForObject(
                "SELECT resource_name FROM ec_integrity_locks WHERE resource_name='meal_schedule'"
                    + " FOR UPDATE",
                String.class);
    }

    /** 校验膳食安排唯一性：同一天同一餐不允许重复安排同一食品。 */
    void checkMealSchedule(Map<String, Object> input, Long id) {
        lockMealSchedule();
        long count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ec_meals WHERE week_day=? AND meal_type=? AND"
                            + " food_id=? AND id<>?",
                        Long.class,
                        input.get("weekDay"),
                        input.get("mealType"),
                        input.get("foodId"),
                        id == null ? -1L : id);
        if (count > 0) throw new ApiException(409, "该食品已加入当天该餐，请编辑原有安排");
    }

    /** 条件更新式占用床位：仅当床位空闲且无生效占用记录时成功，失败返回 400。 */
    void claimBed(long id) {
        requireTransaction();
        int changed =
                jdbc.update(
                        "UPDATE ec_beds SET status='有人' WHERE id=? AND status='空闲' AND NOT EXISTS"
                            + " (SELECT 1 FROM ec_bed_history h WHERE h.bed_id=? AND h.active=1)"
                            + " AND NOT EXISTS (SELECT 1 FROM ec_customers c WHERE c.bed_id=? AND"
                            + " c.status IN ('在住','保留床位'))",
                        id,
                        id,
                        id);
        if (changed != 1) throw new ApiException(400, "该床位已被占用，请重新选择");
    }

    /** 释放床位：仅当该床无生效历史占用、且无其他在住客户时置为空闲。 */
    void releaseBed(long bedId, long customerId) {
        requireTransaction();
        int changed =
                jdbc.update(
                        "UPDATE ec_beds SET status='空闲' WHERE id=? AND status IN ('有人','外出') AND"
                            + " NOT EXISTS (SELECT 1 FROM ec_bed_history h WHERE h.bed_id=? AND"
                            + " h.active=1) AND NOT EXISTS (SELECT 1 FROM ec_customers c WHERE"
                            + " c.bed_id=? AND c.id<>? AND c.status IN ('在住','保留床位'))",
                        bedId,
                        bedId,
                        bedId,
                        customerId);
        if (changed != 1) throw new ApiException(409, "床位使用状态已变化，请刷新后重试");
    }

    /** 变更已占用床位的状态（如"有人"->"外出"），采用条件更新避免并发覆盖。 */
    void changeOccupiedBedStatus(long bedId, long customerId, String expected, String next) {
        requireTransaction();
        int changed =
                jdbc.update(
                        "UPDATE ec_beds SET status=? WHERE id=? AND status=? AND EXISTS (SELECT 1"
                            + " FROM ec_bed_history h WHERE h.bed_id=? AND h.customer_id=? AND"
                            + " h.active=1)",
                        next,
                        bedId,
                        expected,
                        bedId,
                        customerId);
        if (changed != 1) throw new ApiException(409, "床位使用状态已变化，请刷新后重试");
    }

    /** 扣减服务余量（原子 UPDATE）：余量不足、过期或项目停用时失败。 */
    void consumeService(
            long serviceId, long customerId, long itemId, long count, LocalDate careDay) {
        requireTransaction();
        if (count <= 0) throw new ApiException(400, "护理数量必须为正整数");
        int changed =
                jdbc.update(
                        "UPDATE ec_services SET nurse_number=nurse_number-? WHERE id=? AND"
                            + " customer_id=? AND item_id=? AND nurse_number>=? AND buy_time<=? AND"
                            + " maturity_time>=? AND maturity_time>=? AND EXISTS (SELECT 1 FROM"
                            + " ec_care_items i WHERE i.id=ec_services.item_id AND i.status='启用')",
                        count,
                        serviceId,
                        customerId,
                        itemId,
                        count,
                        careDay.toString(),
                        careDay.toString(),
                        LocalDate.now().toString());
        if (changed != 1) throw new ApiException(400, "服务余量不足、已过期或护理项目已停用，请刷新后重试");
    }

    /** 以条件更新（compare-and-set）方式写入审批结果，防止重复审批。 */
    void decideApplication(String table, long id, Map<String, Object> patch) {
        requireTransaction();
        if (!Set.of("outings", "checkouts").contains(table))
            throw new IllegalArgumentException("unknown application type");
        int changed =
                jdbc.update(
                        "UPDATE ec_"
                                + table
                                + " SET audit_status=?,audit_person=?,audit_time=?,remarks=? WHERE"
                                + " id=? AND audit_status=0",
                        patch.get("auditStatus"),
                        patch.get("auditPerson"),
                        patch.get("auditTime"),
                        patch.get("remarks"),
                        id);
        if (changed != 1) throw new ApiException(400, "该申请已审批或撤回，不能重复操作");
    }

    /** 查询指定表的全部记录（按 id 升序），返回驼峰命名的 Map 列表。 */
    public List<Map<String, Object>> all(String table) {
        return jdbc.query(
                "SELECT * FROM ec_" + checkedTable(table) + " ORDER BY id", rowMapper(table));
    }

    /** 校验表名是否在已注册的白名单中，返回原表名。 */
    String checkedTable(String table) {
        if (!schema.containsKey(table)) throw new IllegalArgumentException("unknown table");
        return table;
    }

    /** 根据表结构元数据构建行映射器，把数据库列转换成驼峰命名。 */
    RowMapper<Map<String, Object>> rowMapper(String table) {
        LinkedHashMap<String, String> fields = schema.get(checkedTable(table));
        return (rs, n) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", rs.getLong("id"));
            fields.forEach(
                    (f, t) -> {
                        try {
                            Object value = rs.getObject(snake(f));
                            row.put(f, value);
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    });
            if (table.equals("bed_history"))
                row.put("active", Objects.equals(row.get("active"), 1L));
            return row;
        };
    }

    /** 按主键查询单条记录，不存在时返回 404。 */
    public Map<String, Object> get(String table, long id) {
        return jdbc
                .query(
                        "SELECT * FROM ec_" + checkedTable(table) + " WHERE id=?",
                        rowMapper(table),
                        id)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ApiException(404, "记录不存在"));
    }

    /**
     * 按指定字段查询记录（返回列表）。
     *
     * <p>字段名必须来自表结构白名单，绝不直接拼接请求字段名；{@code value} 为 null 时
     * 生成 IS NULL 条件。
     */
    public List<Map<String, Object>> findBy(String table, String field, Object value) {
        checkedTable(table);
        if (!field.equals("id") && !schema.get(table).containsKey(field))
            throw new IllegalArgumentException("unknown column");
        String sql =
                "SELECT * FROM ec_"
                        + table
                        + " WHERE "
                        + snake(field)
                        + (value == null ? " IS NULL" : "=?")
                        + " ORDER BY id";
        return value == null
                ? jdbc.query(sql, rowMapper(table))
                : jdbc.query(sql, rowMapper(table), value);
    }

    /**
     * 插入一条记录并返回插入后的完整行（含自增 id）。
     * 对 meals 表会额外做膳食唯一性校验，并在必要时套用事务。
     */
    public Map<String, Object> insert(String table, Map<String, Object> input) {
        if (table.equals("meals")) {
            if (!TransactionSynchronizationManager.isActualTransactionActive())
                return mutate(() -> insert(table, input));
            checkMealSchedule(input, null);
        }
        var cols = columns(table, input);
        if (cols.isEmpty()) throw new ApiException(400, "请填写数据");
        String sql =
                "INSERT INTO ec_"
                        + table
                        + " ("
                        + String.join(",", cols.keySet().stream().map(Database::snake).toList())
                        + ") VALUES ("
                        + String.join(",", Collections.nCopies(cols.size(), "?"))
                        + ")";
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(
                con -> {
                    PreparedStatement ps =
                            con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                    int i = 1;
                    for (Object value : cols.values()) ps.setObject(i++, value);
                    return ps;
                },
                keys);
        return get(table, Objects.requireNonNull(keys.getKey()).longValue());
    }

    /** 更新一条记录并返回更新后的完整行；对 meals 表会做膳食唯一性校验。 */
    public Map<String, Object> update(String table, long id, Map<String, Object> input) {
        if (table.equals("meals")) {
            if (!TransactionSynchronizationManager.isActualTransactionActive())
                return mutate(() -> update(table, id, input));
            Map<String, Object> merged = new LinkedHashMap<>(get(table, id));
            merged.putAll(input);
            checkMealSchedule(merged, id);
        }
        get(table, id);
        var cols = columns(table, input);
        if (cols.isEmpty()) return get(table, id);
        String sql =
                "UPDATE ec_"
                        + table
                        + " SET "
                        + String.join(
                                ",", cols.keySet().stream().map(f -> snake(f) + "=?").toList())
                        + " WHERE id=?";
        List<Object> vals = new ArrayList<>(cols.values());
        vals.add(id);
        jdbc.update(sql, vals.toArray());
        return get(table, id);
    }

    /** 从输入中筛出该表允许的列，并做类型归一化（布尔转 0/1、空串转 null）。 */
    LinkedHashMap<String, Object> columns(String table, Map<String, Object> input) {
        LinkedHashMap<String, Object> out = new LinkedHashMap<>();
        schema.get(table)
                .forEach(
                        (f, t) -> {
                            if (input.containsKey(f)) {
                                Object v = input.get(f);
                                if (v instanceof Boolean b) v = b ? 1L : 0L;
                                if (v instanceof String s
                                        && s.isBlank()
                                        && !t.startsWith("VARCHAR")) v = null;
                                out.put(f, v);
                            }
                        });
        return out;
    }

    /** 删除一条记录；对 meals 表会先锁定膳食日历保证并发安全。 */
    public void delete(String table, long id) {
        if (table.equals("meals")) {
            if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                mutate(
                        () -> {
                            delete(table, id);
                            return null;
                        });
                return;
            }
            lockMealSchedule();
        }
        get(table, id);
        jdbc.update("DELETE FROM ec_" + table + " WHERE id=?", id);
    }

    /** 把任意值安全转换为 long；空值返回 0，非法数字返回 400。 */
    public static long number(Object value) {
        if (value == null || value.toString().isBlank()) return 0;
        try {
            return Long.parseLong(value.toString());
        } catch (Exception e) {
            throw new ApiException(400, "数字格式不正确");
        }
    }

    /** 把任意值安全转换为去除首尾空白的字符串；null 返回空串。 */
    public static String text(Object value) {
        return value == null ? "" : value.toString().strip();
    }

    /** 便捷构建有序 Map：参数按 key, value, key, value ... 成对传入。 */
    public static Map<String, Object> map(Object... values) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) m.put((String) values[i], values[i + 1]);
        return m;
    }

    /** 非演示模式首次启动：按配置创建系统管理员账号并初始化床位。 */
    void bootstrapAdministrator() {
        String username = text(bootstrapUsername),
                password = bootstrapPassword == null ? "" : bootstrapPassword;
        if (!username.matches("[a-zA-Z0-9_-]{3,30}"))
            throw new IllegalStateException(
                    "非演示模式首次启动必须设置 ELDERCARE_ADMIN_USERNAME（3至30位字母、数字或下划线）");
        if (password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72
                || Set.of("Admin@123", "Care@123").contains(password)
                || password.equals(username))
            throw new IllegalStateException(
                    "非演示模式首次启动必须设置 ELDERCARE_ADMIN_PASSWORD（至少12个字符，UTF-8编码不超过72字节，不能使用演示密码或账号本身）");
        insert(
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
        if (jdbc.queryForObject("SELECT COUNT(*) FROM ec_beds", Long.class) > 0) return;
        for (int floor = 1; floor <= 3; floor++)
            for (int room = 1; room <= 4; room++)
                for (int b = 1; b <= 2; b++)
                    insert(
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
        insert(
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
        insert(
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
        insert(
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
        insert(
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
            insert(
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
            insert("care_levels", map("levelName", levels[i], "levelStatus", "启用"));
            for (long item : new long[][] {{2, 6, 8}, {1, 2, 3, 6}, {1, 2, 4, 5, 6, 7}}[i])
                insert("level_items", map("levelId", i + 1, "itemId", item));
        }
        LocalDate today = LocalDate.now();
        String[] customerNames = {
            "张建国", "李淑珍", "王德明", "赵秀兰", "刘志远", "陈桂芳", "周文华", "吴佩兰", "郑国安", "孙静宜", "许德海", "林月英"
        };
        for (int i = 0; i < customerNames.length; i++) {
            long bed = i + 1, user = 2 + i % 3, level = 1 + i % 3;
            LocalDate start = today.minusDays(20 + i * 7);
            Map<String, Object> b = get("beds", bed);
            insert(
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
            update("beds", bed, map("status", "有人"));
            insert(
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
            for (var relation : all("level_items"))
                if (number(relation.get("levelId")) == level)
                    insert(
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
            insert(
                    "preferences",
                    map(
                            "customerId",
                            i + 1,
                            "preferences",
                            i % 2 == 0 ? "清淡、软食" : "少盐、温热",
                            "attention",
                            i % 3 == 1 ? "低糖，避免坚硬食物" : "均衡营养，适量水果",
                            "remark",
                            "家属已确认饮食偏好"));
        }
        for (int i = 0; i < 15; i++) {
            long cust = 1 + i % 6;
            var svc =
                    all("services").stream()
                            .filter(s -> number(s.get("customerId")) == cust)
                            .findFirst()
                            .orElseThrow();
            insert(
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
                            get("customers", cust).get("userId"),
                            "serviceId",
                            svc.get("id")));
            update(
                    "services",
                    number(svc.get("id")),
                    map("nurseNumber", number(svc.get("nurseNumber")) - 1));
        }
        insert(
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
        update("beds", 2, map("status", "外出"));
        insert(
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
        insert(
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
            "山药小米粥", "清蒸鲈鱼", "时蔬豆腐羹", "燕麦牛奶", "香菇鸡肉饭", "南瓜蒸蛋", "红枣银耳羹", "青菜肉末面", "清炒西兰花"
        };
        for (int i = 0; i < foods.length; i++)
            insert(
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
                    insert(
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
