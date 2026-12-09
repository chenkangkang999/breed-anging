package com.neuedu.eldercare;

import static com.neuedu.eldercare.dao.Database.number;

import static org.junit.jupiter.api.Assertions.*;

import com.neuedu.eldercare.dao.Database;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * 护理记录查询集成测试：验证分页、关键词导出以及客户数据范围隔离（管家只能看自己客户）。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties =
                "spring.datasource.url=jdbc:h2:mem:careQuery;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class CareRecordsQueryIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired Database database;
    private static final ParameterizedTypeReference<Map<String, Object>> JSON =
            new ParameterizedTypeReference<>() {};

    private String login(String username, String password) {
        var response =
                http.postForEntity(
                        "/api/auth/login",
                        Map.of("username", username, "password", password),
                        Map.class);
        assertEquals(200, response.getStatusCode().value());
        return (String) response.getBody().get("token");
    }

    private ResponseEntity<Map<String, Object>> get(String path, String token) {
        var headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        return http.exchange("/api" + path, HttpMethod.GET, new HttpEntity<>(headers), JSON);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(Map<String, Object> payload, String key) {
        return (List<Map<String, Object>>) payload.get(key);
    }

    /** 验证护理记录的分页、导出与今日统计都遵循客户数据范围隔离。 */
    @Test
    void pageExportAndSummaryRespectCustomerScope() {
        String admin = login("admin", "Admin@123");
        String caregiver = login("care", "Care@123");
        List<Map<String, Object>> assigned = rows(get("/state", caregiver).getBody(), "customers");
        long own = number(assigned.get(0).get("id"));
        long other =
                rows(get("/state", admin).getBody(), "customers").stream()
                        .map(c -> number(c.get("id")))
                        .filter(id -> assigned.stream().noneMatch(c -> number(c.get("id")) == id))
                        .findFirst()
                        .orElseThrow();

        String today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();
        database.jdbc.update(
                "INSERT INTO"
                    + " ec_care_records(customer_id,nursing_time,nursing_content,nursing_count)"
                    + " VALUES (?,?,?,?)",
                own,
                today + "T08:00",
                "分页验证 100%_A",
                1);
        database.jdbc.update(
                "INSERT INTO"
                    + " ec_care_records(customer_id,nursing_time,nursing_content,nursing_count)"
                    + " VALUES (?,?,?,?)",
                own,
                today + "T09:00",
                "分页验证 100%_B",
                1);
        database.jdbc.update(
                "INSERT INTO"
                    + " ec_care_records(customer_id,nursing_time,nursing_content,nursing_count)"
                    + " VALUES (?,?,?,?)",
                own,
                today + "T10:00",
                "分页验证 100xyB",
                1);
        database.jdbc.update(
                "INSERT INTO"
                    + " ec_care_records(customer_id,nursing_time,nursing_content,nursing_count)"
                    + " VALUES (?,?,?,?)",
                other,
                today + "T08:00",
                "分页验证 100%_保密",
                1);

        var first = get("/care-records?q={keyword}&size=1&page=1", caregiver, "100%_");
        var second = get("/care-records?q={keyword}&size=1&page=2", caregiver, "100%_");
        assertEquals(2, number(first.get("total")));
        assertEquals("分页验证 100%_B", rows(first, "rows").get(0).get("nursingContent"));
        assertEquals("分页验证 100%_A", rows(second, "rows").get(0).get("nursingContent"));
        assertEquals(
                2,
                rows(get("/care-records?q={keyword}&export=true", caregiver, "100%_"), "rows")
                        .size());
        assertEquals(
                3,
                rows(get("/care-records?q={keyword}&export=true", admin, "100%_"), "rows").size());
        assertEquals(
                0,
                number(get("/care-records?customerId=" + other, caregiver).getBody().get("total")));
        assertEquals(
                0,
                number(
                        get("/care-records?customerId=" + other + "&export=true", caregiver)
                                .getBody()
                                .get("total")));
        assertEquals(400, get("/care-records?size=101", admin).getStatusCode().value());
        assertEquals(401, get("/care-records", null).getStatusCode().value());

        var legacy = get("/state", caregiver).getBody();
        var summary = get("/state?includeCareRecords=false", caregiver).getBody();
        long count =
                rows(legacy, "careRecords").stream()
                        .filter(row -> row.get("nursingTime").toString().startsWith(today))
                        .count();
        assertFalse(summary.containsKey("careRecords"));
        assertEquals(count, number(summary.get("todayCareRecordCount")));
    }

    private Map<String, Object> get(String path, String token, String keyword) {
        var auth = new HttpHeaders();
        auth.setBearerAuth(token);
        var response =
                http.exchange("/api" + path, HttpMethod.GET, new HttpEntity<>(auth), JSON, keyword);
        assertEquals(
                200, response.getStatusCode().value(), () -> String.valueOf(response.getBody()));
        return response.getBody();
    }
}
