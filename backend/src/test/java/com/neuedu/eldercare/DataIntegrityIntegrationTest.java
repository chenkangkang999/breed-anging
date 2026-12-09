package com.neuedu.eldercare;

import static com.neuedu.eldercare.dao.Database.*;

import static org.junit.jupiter.api.Assertions.*;

import com.neuedu.eldercare.dao.Database;
import com.neuedu.eldercare.dao.DemoDataSeeder;
import com.neuedu.eldercare.dao.SchemaInitializer;
import com.neuedu.eldercare.service.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/**
 * 数据完整性集成测试：用多个独立的 Service/Database 实例模拟多实例并发，
 * 刻意绕开 JVM 内的 synchronized 互斥，验证数据库层面的条件更新与行锁仍能保证一致性。
 */
class DataIntegrityIntegrationTest {
    Database db;
    Map<String, Object> admin, caregiver;

    Database database(String url) {
        var source = new DriverManagerDataSource(url, "sa", "");
        return new Database(
                new JdbcTemplate(source),
                new TransactionTemplate(new DataSourceTransactionManager(source)));
    }

    /** 用指定数据源构建表结构初始化器（模拟应用启动时建表与写种子数据）。 */
    SchemaInitializer initializer(Database instance) {
        return new SchemaInitializer(
                instance, new DemoDataSeeder(instance, new BCryptPasswordEncoder()));
    }

    @BeforeEach
    void setup() {
        db =
                database(
                        "jdbc:h2:mem:integrity_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
        initializer(db).initialize();
        admin = db.get("users", 1);
        caregiver = db.get("users", 2);
    }

    Database independentInstance(CyclicBarrier claimBarrier) {
        var second =
                new Database(db.jdbc, db.transactions) {
                    @Override
                    public void claimBed(long id) {
                        if (claimBarrier != null) await(claimBarrier);
                        super.claimBed(id);
                    }
                };
        second.schema.putAll(db.schema);
        return second;
    }

    // 用指定数据源构建膳食服务，模拟另一个应用实例
    MealService meals(Database instance) {
        return new MealService(instance);
    }

    CustomerService customers(Database instance) {
        return new CustomerService(instance);
    }

    CareService care(Database instance) {
        return new CareService(instance, new CustomerService(instance));
    }

    ApprovalService approvals(Database instance) {
        return new ApprovalService(instance, new CustomerService(instance));
    }

    static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    List<Object> race(Supplier<?> first, Supplier<?> second) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CyclicBarrier(2);
        try {
            List<Future<Object>> tasks =
                    List.of(
                            pool.submit(() -> outcome(start, first)),
                            pool.submit(() -> outcome(start, second)));
            List<Object> results = new ArrayList<>();
            for (var task : tasks) results.add(task.get(15, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    Object outcome(CyclicBarrier start, Supplier<?> action) {
        await(start);
        try {
            return action.get();
        } catch (ApiException e) {
            return e;
        }
    }

    void oneSuccess(List<Object> results) {
        assertEquals(
                1,
                results.stream().filter(r -> !(r instanceof ApiException)).count(),
                results.toString());
        assertEquals(
                1,
                results.stream().filter(r -> r instanceof ApiException).count(),
                results.toString());
    }

    long count(String sql, Object... args) {
        return db.jdbc.queryForObject(sql, Long.class, args);
    }

    Map<String, Object> applicant(String idcard, long bed) {
        LocalDate now = LocalDate.now();
        return map(
                "customerName",
                "并发入住测试",
                "customerAge",
                73,
                "customerSex",
                "女",
                "idcard",
                idcard,
                "checkinDate",
                now.toString(),
                "expirationDate",
                now.plusYears(1).toString(),
                "contactTel",
                "13912345678",
                "bedId",
                bed,
                "userId",
                2);
    }

    /** 并发入住同一床位，数据库边界只能有一个成功。 */
    @Test
    void twoAdmissionsToOneBedHaveOneWinnerAtDatabaseBoundary() throws Exception {
        var rendezvous = new CyclicBarrier(2);
        var a = customers(independentInstance(rendezvous));
        var b = customers(independentInstance(rendezvous));
        // 两个请求都要先通过各自的读取校验，再在条件更新 SQL 上竞争
        oneSuccess(
                race(
                        () -> a.create(admin, applicant("320102195105158881", 13)),
                        () -> b.create(admin, applicant("320102195105158882", 13))));
        assertEquals(1, count("SELECT COUNT(*) FROM ec_customers WHERE bed_id=13 AND status='在住'"));
        assertEquals(1, count("SELECT COUNT(*) FROM ec_bed_history WHERE bed_id=13 AND active=1"));
        assertEquals("有人", db.get("beds", 13).get("status"));
    }

    /** 并发调换到同一目标床位，失败方保持原床位与历史不变。 */
    @Test
    void competingTransfersKeepLosersOldBedAndHistoryIntact() throws Exception {
        var rendezvous = new CyclicBarrier(2);
        var a = customers(independentInstance(rendezvous));
        var b = customers(independentInstance(rendezvous));
        oneSuccess(
                race(
                        () -> a.transfer(admin, 1, map("bedId", 13, "reason", "调床A")),
                        () -> b.transfer(admin, 3, map("bedId", 13, "reason", "调床B"))));
        assertEquals(1, count("SELECT COUNT(*) FROM ec_bed_history WHERE bed_id=13 AND active=1"));
        for (long id : List.of(1L, 3L)) {
            var customer = db.get("customers", id);
            long currentBed = number(customer.get("bedId"));
            assertEquals("有人", db.get("beds", currentBed).get("status"));
            assertEquals(
                    1,
                    count(
                            "SELECT COUNT(*) FROM ec_bed_history WHERE customer_id=? AND bed_id=?"
                                + " AND active=1",
                            id,
                            currentBed));
            assertEquals(currentBed == 13 ? "空闲" : "有人", db.get("beds", id).get("status"));
            assertEquals(
                    currentBed == 13 ? 2 : 1,
                    count("SELECT COUNT(*) FROM ec_bed_history WHERE customer_id=?", id));
        }
    }

    Map<String, Object> serviceForOneUse() {
        var service =
                db.all("services").stream()
                        .filter(
                                s ->
                                        number(s.get("customerId")) == 1
                                                && number(s.get("itemId")) == 2)
                        .findFirst()
                        .orElseThrow();
        return db.mutate(
                () ->
                        db.update(
                                "services",
                                number(service.get("id")),
                                map(
                                        "nurseNumber",
                                        1,
                                        "buyTime",
                                        LocalDate.now().minusDays(1).toString(),
                                        "maturityTime",
                                        LocalDate.now().plusDays(1).toString())));
    }

    Map<String, Object> careInput(long id, long count, String content) {
        return map(
                "customerId",
                1,
                "itemId",
                2,
                "serviceId",
                id,
                "nursingCount",
                count,
                "nursingContent",
                content,
                "nursingTime",
                LocalDateTime.now().minusMinutes(1).withSecond(0).withNano(0).toString());
    }

    /** 剩余一次护理余量不能被两个服务实例重复扣减。 */
    @Test
    void oneRemainingCareUseCannotBeSpentTwiceAcrossServiceInstances() throws Exception {
        long sid = number(serviceForOneUse().get("id"));
        long before = count("SELECT COUNT(*) FROM ec_care_records WHERE service_id=?", sid);
        var a = care(independentInstance(null));
        var b = care(independentInstance(null));
        oneSuccess(
                race(
                        () -> a.care(caregiver, careInput(sid, 1, "护理A")),
                        () -> b.care(caregiver, careInput(sid, 1, "护理B"))));
        assertEquals(0, number(db.get("services", sid).get("nurseNumber")));
        assertEquals(
                before + 1, count("SELECT COUNT(*) FROM ec_care_records WHERE service_id=?", sid));
    }

    /** 条件扣减即使不加客户锁也能阻止独立事务的重复扣量。 */
    @Test
    void conditionalDecrementAlsoGuardsIndependentTransactionsWithoutCustomerLock()
            throws Exception {
        long sid = number(serviceForOneUse().get("id"));
        Database a = independentInstance(null), b = independentInstance(null);
        oneSuccess(
                race(
                        () ->
                                a.mutate(
                                        () -> {
                                            a.consumeService(sid, 1, 2, 1, LocalDate.now());
                                            return true;
                                        }),
                        () ->
                                b.mutate(
                                        () -> {
                                            b.consumeService(sid, 1, 2, 1, LocalDate.now());
                                            return true;
                                        })));
        assertEquals(0, number(db.get("services", sid).get("nurseNumber")));
    }

    /** 非法数量与记录写入失败时，已扣的余量必须回滚。 */
    @Test
    void invalidCareCountsAndFailedRecordInsertionDoNotConsumeBalance() {
        long sid = number(serviceForOneUse().get("id"));
        var service = care(db);
        for (long count : List.of(0L, -1L, 2L))
            assertThrows(
                    ApiException.class,
                    () -> service.care(caregiver, careInput(sid, count, "数量边界")));
        assertThrows(
                DataAccessException.class,
                () -> service.care(caregiver, careInput(sid, 1, "长".repeat(256))));
        assertEquals(1, number(db.get("services", sid).get("nurseNumber")), "记录写入失败必须回滚此前的SQL扣量");
        db.mutate(
                () ->
                        db.update(
                                "services",
                                sid,
                                map("maturityTime", LocalDate.now().minusDays(1).toString())));
        assertThrows(ApiException.class, () -> service.care(caregiver, careInput(sid, 1, "过期服务")));
        assertEquals(1, number(db.get("services", sid).get("nurseNumber")));
    }

    /** 并发审批同一申请，最终只能产生一个审批结果。 */
    @Test
    void competingApprovalDecisionsProduceExactlyOneFinalDecision() throws Exception {
        var service = approvals(db);
        var input =
                map(
                        "customerId",
                        7,
                        "outgoingReason",
                        "并发审批测试",
                        "outgoingTime",
                        LocalDate.now().toString(),
                        "expectedReturnTime",
                        LocalDate.now().plusDays(1).toString(),
                        "escorted",
                        "家属",
                        "relation",
                        "子女",
                        "escortedTel",
                        "13912345678");
        long id =
                number(
                        ((Map<String, Object>) service.apply(caregiver, "outings", input))
                                .get("id"));
        var a = approvals(independentInstance(null));
        var b = approvals(independentInstance(null));
        oneSuccess(
                race(
                        () -> a.approve(admin, "outings", id, map("approved", true)),
                        () -> b.approve(admin, "outings", id, map("approved", false))));
        long audit = number(db.get("outings", id).get("auditStatus"));
        assertTrue(audit == 1 || audit == 2);
        assertEquals(audit == 1 ? "外出" : "有人", db.get("beds", 7).get("status"));
    }

    /** 膳食唯一性约束覆盖新增、修改与并发实例。 */
    @Test
    void scheduleUniquenessCoversCreateUpdateAndConcurrentInstances() throws Exception {
        var service = meals(db);
        var existing = db.all("meals").get(0);
        Map<String, Object> same =
                map(
                        "weekDay",
                        existing.get("weekDay"),
                        "mealType",
                        existing.get("mealType"),
                        "foodId",
                        existing.get("foodId"),
                        "taste",
                        "不同口味也不是新条目");
        assertEquals(
                409,
                assertThrows(ApiException.class, () -> service.createMeal(admin, same))
                        .status);
        long other = number(db.all("meals").get(1).get("id"));
        assertEquals(
                409,
                assertThrows(ApiException.class, () -> service.updateMeal(admin, other, same))
                        .status);
        long food =
                number(
                        db.insert(
                                        "foods",
                                        map(
                                                "foodName",
                                                "并发食品",
                                                "foodType",
                                                "主食",
                                                "price",
                                                8,
                                                "isHalal",
                                                0))
                                .get("id"));
        Map<String, Object> newSlot =
                map("weekDay", "周日", "mealType", 3, "foodId", food, "taste", "清淡");
        var a = meals(independentInstance(null));
        var b = meals(independentInstance(null));
        oneSuccess(
                race(
                        () -> a.createMeal(admin, newSlot),
                        () -> b.createMeal(admin, newSlot)));
        assertEquals(
                1,
                count(
                        "SELECT COUNT(*) FROM ec_meals WHERE week_day='周日' AND meal_type=3 AND"
                            + " food_id=?",
                        food));
    }

    /** 历史重复膳食数据被保留，迁移可重试且不自动去重。 */
    @Test
    void existingH2FileWithLegacyDuplicatesIsPreservedAndMigrationIsRetryable(@TempDir Path temp) {
        String url =
                "jdbc:h2:file:"
                        + temp.resolve("legacy").toAbsolutePath().toString().replace('\\', '/')
                        + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Database legacy = database(url);
        try {
            initializer(legacy).initialize();
            var original = legacy.all("meals").get(0);
            legacy.jdbc.execute("DROP INDEX ec_meal_slot_food_idx");
            legacy.jdbc.execute("DROP TABLE ec_schema_migrations");
            legacy.jdbc.update(
                    "INSERT INTO ec_meals(week_day,meal_type,food_id,taste) VALUES (?,?,?,?)",
                    original.get("weekDay"),
                    original.get("mealType"),
                    original.get("foodId"),
                    "旧版本重复记录");
            long before = legacy.jdbc.queryForObject("SELECT COUNT(*) FROM ec_meals", Long.class);
            legacy.jdbc.execute("SHUTDOWN");
            Database migrated = database(url);
            initializer(migrated).initialize();
            assertEquals(
                    before,
                    migrated.jdbc.queryForObject("SELECT COUNT(*) FROM ec_meals", Long.class));
            assertEquals(
                    "PENDING_REVIEW",
                    migrated.jdbc.queryForObject(
                            "SELECT status FROM ec_schema_migrations WHERE"
                                + " version='002_unique_meal_schedule'",
                            String.class));
            assertThrows(
                    ApiException.class,
                    () -> meals(migrated).createMeal(admin, original));
            // An explicit user removal, not startup cleanup, makes the next migration retry
            // eligible.
            long duplicate =
                    migrated.jdbc.queryForObject("SELECT MAX(id) FROM ec_meals", Long.class);
            meals(migrated).deleteMeal(admin, duplicate);
            initializer(migrated).migrateIntegrity();
            assertEquals(
                    "APPLIED",
                    migrated.jdbc.queryForObject(
                            "SELECT status FROM ec_schema_migrations WHERE"
                                + " version='002_unique_meal_schedule'",
                            String.class));
            initializer(migrated).initialize(); // Normal restart remains idempotent.
            assertEquals(
                    before - 1,
                    migrated.jdbc.queryForObject("SELECT COUNT(*) FROM ec_meals", Long.class));
        } finally {
            legacy.jdbc.execute("SHUTDOWN");
        }
    }

    /** 非演示模式仅创建配置的管理员和空床位结构。 */
    @Test
    void nonDemoBootstrapCreatesOnlyConfiguredAdminAndEmptyBedStructure() {
        Database production =
                database(
                        "jdbc:h2:mem:bootstrap_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        production.demoEnabled = false;
        production.bootstrapUsername = "centre_admin";
        production.bootstrapPassword = "A-long-private-password-2026";
        initializer(production).initialize();
        assertEquals(1, production.all("users").size());
        var admin = production.all("users").get(0);
        assertEquals("centre_admin", admin.get("username"));
        assertTrue(
                new BCryptPasswordEncoder()
                        .matches(
                                production.bootstrapPassword,
                                text(admin.get("passwordHash"))));
        assertEquals(24, production.all("beds").size());
        assertTrue(production.all("beds").stream().allMatch(b -> "空闲".equals(b.get("status"))));
        for (String table :
                List.of(
                        "customers",
                        "services",
                        "care_records",
                        "outings",
                        "checkouts",
                        "meals",
                        "foods")) assertTrue(production.all(table).isEmpty(), table);
        production.bootstrapUsername = "";
        production.bootstrapPassword = "";
        initializer(production).initialize();
        assertEquals(1, production.all("users").size(), "重启不应覆盖既有管理员或重新要求引导凭据");
    }

    /** 缺失或超长引导凭据时启动失败，且不产生任何演示账号。 */
    @Test
    void missingOrOversizeBootstrapCredentialsFailWithoutAnyDemoAccount() {
        Database production =
                database(
                        "jdbc:h2:mem:bootstrap_missing_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        production.demoEnabled = false;
        assertTrue(
                assertThrows(
                                IllegalStateException.class,
                                () -> initializer(production).initialize())
                        .getMessage()
                        .contains("ELDERCARE_ADMIN_USERNAME"));
        production.bootstrapUsername = "centre_admin";
        production.bootstrapPassword = "密".repeat(25);
        assertTrue(
                assertThrows(
                                IllegalStateException.class,
                                () -> initializer(production).initialize())
                        .getMessage()
                        .contains("ELDERCARE_ADMIN_PASSWORD"));
        assertTrue(production.all("users").isEmpty());
        assertTrue(production.all("customers").isEmpty());
    }
}
