package com.neuedu.eldercare;

import static com.neuedu.eldercare.dao.Database.map;

import static org.junit.jupiter.api.Assertions.*;

import com.neuedu.eldercare.dao.Database;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.Set;

/**
 * 认证与审计的集成测试：验证写操作审计、角色权限，以及账号变更后的会话强制下线。
 * 使用独立内存库（H2）和随机端口运行，不影响演示数据文件。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.datasource.url=jdbc:h2:mem:auth-audit;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            "eldercare.auth.demo-enabled=true"
        })
class AuthenticationAuditIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired Database db;

    /** 验证审计写入、管理员权限，以及修改密码/角色/删除后旧会话被强制下线。 */
    @Test
    void commitsMinimalAdminOnlyAuditAndRevokesChangedSessions() {
        var demo = request(HttpMethod.GET, "/auth/demo", null, null, Map.class);
        assertEquals(Boolean.TRUE, demo.getBody().get("enabled"));
        assertEquals("no-store", demo.getHeaders().getCacheControl());
        var accounts = (Map<?, ?>) demo.getBody().get("accounts");
        var adminDemo = (Map<?, ?>) accounts.get("ADMIN");
        String admin =
                login((String) adminDemo.get("username"), (String) adminDemo.get("password"));

        var created =
                ok(
                        HttpMethod.POST,
                        "/users",
                        map(
                                "username",
                                "auth_test_care",
                                "nickname",
                                "权限测试",
                                "role",
                                "CARE",
                                "phoneNumber",
                                "13900000000",
                                "password",
                                "Initial-test-password"),
                        admin);
        String path = "/users/" + created.get("id");
        String care = login("auth_test_care", "Initial-test-password");
        assertEquals(
                401,
                request(HttpMethod.GET, "/audit", null, null, Map.class).getStatusCode().value());
        assertEquals(
                403,
                request(HttpMethod.GET, "/audit", null, care, Map.class).getStatusCode().value());
        assertEquals(
                400,
                request(HttpMethod.GET, "/audit?limit=101", null, admin, Map.class)
                        .getStatusCode()
                        .value());

        assertEquals(
                400,
                request(HttpMethod.PUT, path, map("role", "unknown"), admin, Map.class)
                        .getStatusCode()
                        .value());
        var audit = request(HttpMethod.GET, "/audit?limit=1", null, admin, Map[].class).getBody();
        assertEquals(1, audit.length);
        assertEquals(
                Set.of("id", "occurredAt", "actorId", "actorRole", "action", "resource"),
                audit[0].keySet());
        assertEquals("CREATE", audit[0].get("action"));
        assertEquals("users", audit[0].get("resource"));
        assertEquals("ADMIN", audit[0].get("actorRole"));
        assertEquals(
                1, request(HttpMethod.GET, "/audit", null, admin, Map[].class).getBody().length);

        ok(HttpMethod.PUT, path, map("nickname", "更新昵称", "passwordHash", "invalid-hash"), admin);
        assertEquals("更新昵称", ok(HttpMethod.GET, "/auth/me", null, care).get("nickname"));
        login("auth_test_care", "Initial-test-password");
        ok(HttpMethod.PUT, path, map("password", "Updated-test-password"), admin);
        assertEquals(
                401,
                request(HttpMethod.GET, "/auth/me", null, care, Map.class).getStatusCode().value());

        String beforeRoleChange = login("auth_test_care", "Updated-test-password");
        ok(HttpMethod.PUT, path, map("role", "ADMIN"), admin);
        ok(HttpMethod.PUT, path, map("role", "CARE"), admin);
        assertEquals(
                401,
                request(HttpMethod.GET, "/auth/me", null, beforeRoleChange, Map.class)
                        .getStatusCode()
                        .value());

        String beforeDeletion = login("auth_test_care", "Updated-test-password");
        ok(HttpMethod.DELETE, path, null, admin);
        assertEquals(
                401,
                request(HttpMethod.GET, "/auth/me", null, beforeDeletion, Map.class)
                        .getStatusCode()
                        .value());
    }

    /** 验证审计保存失败时，业务写入会被事务回滚。 */
    @Test
    void rollsBackTheBusinessWriteIfItsAuditCannotBeSaved() {
        var adminDemo =
                (Map<?, ?>)
                        ((Map<?, ?>)
                                        request(HttpMethod.GET, "/auth/demo", null, null, Map.class)
                                                .getBody()
                                                .get("accounts"))
                                .get("ADMIN");
        String admin =
                login((String) adminDemo.get("username"), (String) adminDemo.get("password"));
        db.jdbc.execute(
                "ALTER TABLE ec_audit_events ADD CONSTRAINT reject_test_audit CHECK (resource <>"
                    + " 'foods')");
        try {
            var response =
                    request(
                            HttpMethod.POST,
                            "/foods",
                            map("foodName", "事务回滚测试食品", "foodType", "配菜", "price", 8),
                            admin,
                            Map.class);
            assertEquals(409, response.getStatusCode().value());
            assertTrue(db.findBy("foods", "foodName", "事务回滚测试食品").isEmpty());
        } finally {
            db.jdbc.execute("ALTER TABLE ec_audit_events DROP CONSTRAINT reject_test_audit");
        }
    }

    private String login(String username, String password) {
        return (String)
                ok(
                                HttpMethod.POST,
                                "/auth/login",
                                map("username", username, "password", password),
                                null)
                        .get("token");
    }

    private Map<?, ?> ok(HttpMethod method, String path, Map<String, Object> body, String token) {
        var response = request(method, path, body, token, Map.class);
        assertEquals(200, response.getStatusCode().value(), path);
        return response.getBody();
    }

    private <T> ResponseEntity<T> request(
            HttpMethod method, String path, Map<String, Object> body, String token, Class<T> type) {
        var headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        return http.exchange("/api" + path, method, new HttpEntity<>(body, headers), type);
    }
}
