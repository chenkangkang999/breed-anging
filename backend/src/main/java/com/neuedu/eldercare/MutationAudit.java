package com.neuedu.eldercare;

import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
class MutationAudit {
  static final int DEFAULT_LIMIT = 50;
  private static final int MAX_LIMIT = 100;
  private final Database db;

  MutationAudit(Database db) {
    this.db = db;
  }

  @PostConstruct
  void initialize() {
    db.jdbc.execute("""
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

  Object write(Supplier<Map<String, Object>> authenticate, String action, String resource,
               Function<Map<String, Object>, Object> operation) {
    // The service's inner REQUIRED transaction joins this one so the event and change commit together.
    return db.mutate(() -> {
      var actor = authenticate.get();
      Object result = operation.apply(actor);
      db.jdbc.update("""
          INSERT INTO ec_audit_events (occurred_at_utc, actor_id, actor_role, action, resource)
          VALUES (?, ?, ?, ?, ?)
          """, Instant.now().toString(), Database.number(actor.get("id")), actor.get("role"), action, resource);
      return result;
    });
  }

  List<Map<String, Object>> recent(Map<String, Object> actor, int limit) {
    EldercareService.adminOnly(actor);
    EldercareService.require(limit >= 1 && limit <= MAX_LIMIT, "审计查询条数应在 1 至 100 之间");
    return db.jdbc.query("""
        SELECT id, occurred_at_utc, actor_id, actor_role, action, resource
        FROM ec_audit_events ORDER BY id DESC LIMIT ?
        """, (row, number) -> Database.map(
            "id", row.getLong("id"), "occurredAt", row.getString("occurred_at_utc"),
            "actorId", row.getLong("actor_id"), "actorRole", row.getString("actor_role"),
            "action", row.getString("action"), "resource", row.getString("resource")), limit);
  }
}
