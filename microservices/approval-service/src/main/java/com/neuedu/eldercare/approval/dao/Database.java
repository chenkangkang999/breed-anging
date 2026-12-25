package com.neuedu.eldercare.approval.dao;

import com.neuedu.eldercare.approval.ApiException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Supplier;

/**
 * 数据访问基础组件：封装 JDBC 增删改查、事务执行与跨表原子操作（行锁、床位占用、
 * 服务余量扣减、审批状态更新等），是各业务 DAO 的公共底座。
 *
 * <p>安全设计：所有 SQL 的表名、列名均来自启动时注册的表结构白名单 {@link #schema}，
 * 绝不直接拼接请求参数，杜绝 SQL 注入。表结构注册与建表在 {@link SchemaInitializer} 中完成，
 * 演示数据初始化在 {@link DemoDataSeeder} 中完成。
 */
@Component
public class Database {
    /** JDBC 模板，供各 DAO 执行 SQL。 */
    public final JdbcTemplate jdbc;
    /** 事务模板：{@link #mutate} 用它包裹写操作。 */
    public final TransactionTemplate transactions;
    /** 表结构白名单：表名 -> (字段名 -> 列类型)，建表时由 {@link SchemaInitializer} 注册。 */
    public final Map<String, LinkedHashMap<String, String>> schema = new LinkedHashMap<>();
    /** 是否启用演示账号，来自配置 {@code eldercare.auth.demo-enabled}。 */
    @Value("${eldercare.database.initialize:true}")
    private boolean initializeDatabase = true;

    public boolean initializesDatabase() {
        return initializeDatabase;
    }

    @Value("${eldercare.auth.demo-enabled:true}")
    public boolean demoEnabled = true;
    /** 非演示模式首次启动的管理员账号，来自配置 {@code eldercare.bootstrap.admin-username}。 */
    @Value("${eldercare.bootstrap.admin-username:}")
    public String bootstrapUsername = "";
    /** 非演示模式首次启动的管理员密码，来自配置 {@code eldercare.bootstrap.admin-password}。 */
    @Value("${eldercare.bootstrap.admin-password:}")
    public String bootstrapPassword = "";

    public Database(JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    /** 把驼峰命名转换为下划线命名，如 {@code customerName -> customer_name}。 */
    static String snake(String s) {
        return s.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    // ---------- 事务与锁 ----------

    /** 在事务中执行写操作；synchronized 提供 JVM 内的串行化保护，跨实例一致性靠数据库锁。 */
    public synchronized <T> T mutate(Supplier<T> action) {
        return transactions.execute(status -> action.get());
    }

    /** 校验当前必须处于事务中，否则抛异常（跨表原子操作的前置条件）。 */
    public void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Integrity guards require an active transaction");
    }

    /** 对指定记录加数据库行锁（SELECT ... FOR UPDATE），记录不存在返回 404。 */
    public void lockRow(String table, long id) {
        requireTransaction();
        if (!schema.containsKey(table)) throw new IllegalArgumentException("unknown table");
        if (jdbc.queryForList(
                        "SELECT id FROM ec_" + table + " WHERE id=? FOR UPDATE", Long.class, id)
                .isEmpty()) throw new ApiException(404, "记录不存在");
    }

    /** 锁定膳食日历的完整性锁，串行化膳食安排的并发写入。 */
    public void lockMealSchedule() {
        requireTransaction();
        jdbc.queryForObject(
                "SELECT resource_name FROM ec_integrity_locks WHERE resource_name='meal_schedule'"
                    + " FOR UPDATE",
                String.class);
    }

    // ---------- 跨表原子操作（由对应业务 DAO 调用） ----------

    /** 条件更新式占用床位：仅当床位空闲且无生效占用记录时成功，失败返回 400。 */
    public void claimBed(long id) {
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
    public void releaseBed(long bedId, long customerId) {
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

    /** 变更已占用床位的状态（如"有人"->"外出"），条件更新避免并发覆盖。 */
    public void changeOccupiedBedStatus(long bedId, long customerId, String expected, String next) {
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
    public void consumeService(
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
    public void decideApplication(String table, long id, Map<String, Object> patch) {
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

    // ---------- 增删改查 ----------

    /** 查询指定表的全部记录（按 id 升序），返回驼峰命名的 Map 列表。 */
    public List<Map<String, Object>> all(String table) {
        return jdbc.query(
                "SELECT * FROM ec_" + checkedTable(table) + " ORDER BY id", rowMapper(table));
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

    /** 插入一条记录并返回插入后的完整行（含自增 id）。 */
    public Map<String, Object> insert(String table, Map<String, Object> input) {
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

    /** 更新一条记录并返回更新后的完整行。 */
    public Map<String, Object> update(String table, long id, Map<String, Object> input) {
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

    /** 删除一条记录。 */
    public void delete(String table, long id) {
        get(table, id);
        jdbc.update("DELETE FROM ec_" + table + " WHERE id=?", id);
    }

    // ---------- 内部工具 ----------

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
                            row.put(f, rs.getObject(snake(f)));
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    });
            if (table.equals("bed_history"))
                row.put("active", Objects.equals(row.get("active"), 1L));
            return row;
        };
    }

    // ---------- 静态工具 ----------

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
}
