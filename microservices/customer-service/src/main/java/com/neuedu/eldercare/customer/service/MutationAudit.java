package com.neuedu.eldercare.customer.service;

import static com.neuedu.eldercare.customer.dao.Database.map;
import static com.neuedu.eldercare.customer.dao.Database.number;

import com.neuedu.eldercare.customer.dao.Database;

import jakarta.annotation.PostConstruct;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 操作审计：把每一次"写操作"（增删改、审批、购买等）记录到审计事件表。
 *
 * <p>审计与业务变更在同一事务内提交，保证"要么都成功、要么都失败"，
 * 从而确保审计记录与实际数据变更一致，便于追溯操作者与操作内容。
 */
@Component
public class MutationAudit {

    /** 审计查询默认返回条数。 */
    public static final int DEFAULT_LIMIT = 50;

    /** 审计查询单次最大返回条数。 */
    private static final int MAX_LIMIT = 100;

    private final Database db;

    public MutationAudit(Database db) {
        this.db = db;
    }

    /** 初始化审计事件表（幂等，已存在则不重复创建）。 */
    @PostConstruct
    void initialize() {
        if (!db.initializesDatabase()) return;
        db.jdbc.execute(
                """
                CREATE TABLE IF NOT EXISTS ec_audit_events (
                  id BIGINT AUTO_INCREMENT PRIMARY KEY,
                  occurred_at_utc VARCHAR(40) NOT NULL,
                  actor_id BIGINT NOT NULL,
                  actor_role VARCHAR(12) NOT NULL,
                  action VARCHAR(24) NOT NULL,
                  resource VARCHAR(36) NOT NULL
                )
                """);
    }

    /**
     * 在事务中执行一次受审计的写操作：先认证身份，再执行业务，最后写入审计事件。
     *
     * @param authenticate 返回当前操作者信息的函数
     * @param action       动作类型，如 CREATE / UPDATE / DELETE / REVIEW 等
     * @param resource     被操作的资源（表 / 业务对象）
     * @param operation    实际业务逻辑，接收操作者并返回结果
     * @return 业务操作的结果
     */
    public Object write(
            Supplier<Map<String, Object>> authenticate,
            String action,
            String resource,
            Function<Map<String, Object>, Object> operation) {
        // 业务逻辑内部的事务会加入当前事务，使审计事件与数据变更一起提交
        return db.mutate(
                () -> {
                    var actor = authenticate.get();
                    Object result = operation.apply(actor);
                    db.jdbc.update(
                            """
INSERT INTO ec_audit_events (occurred_at_utc, actor_id, actor_role, action, resource)
VALUES (?, ?, ?, ?, ?)
""",
                            Instant.now().toString(),
                            number(actor.get("id")),
                            actor.get("role"),
                            action,
                            resource);
                    return result;
                });
    }

    /**
     * 查询最近的审计记录（仅管理员可用）。
     *
     * @param actor 当前操作者
     * @param limit 返回条数，范围 1~100
     */
    public List<Map<String, Object>> recent(Map<String, Object> actor, int limit) {
        AccountService.adminOnly(actor);
        Validations.require(limit >= 1 && limit <= MAX_LIMIT, "审计查询条数应在 1 至 100 之间");
        return db.jdbc.query(
                """
                SELECT id, occurred_at_utc, actor_id, actor_role, action, resource
                FROM ec_audit_events ORDER BY id DESC LIMIT ?
                """,
                (row, n) ->
                        map(
                                "id",
                                row.getLong("id"),
                                "occurredAt",
                                row.getString("occurred_at_utc"),
                                "actorId",
                                row.getLong("actor_id"),
                                "actorRole",
                                row.getString("actor_role"),
                                "action",
                                row.getString("action"),
                                "resource",
                                row.getString("resource")),
                limit);
    }
}
