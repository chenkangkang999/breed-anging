package com.neuedu.eldercare;

import static com.neuedu.eldercare.dao.Database.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

import java.time.*;
import java.util.*;

/** 业务流程集成测试：通过真实 HTTP 请求覆盖核心业务，运行在独立内存库上， 绝不触碰演示数据文件。 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.datasource.url=jdbc:h2:mem:workflow;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
        })
class WorkflowIntegrationTest {
    @Autowired TestRestTemplate http;

    ResponseEntity<Map> request(
            String method, String path, Map<String, Object> body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        return http.exchange(
                "/api" + path,
                HttpMethod.valueOf(method),
                new HttpEntity<>(body, headers),
                Map.class);
    }

    Map<String, Object> ok(String method, String path, Map<String, Object> body, String token) {
        var response = request(method, path, body, token);
        assertEquals(200, response.getStatusCode().value(), path + " " + response.getBody());
        return response.getBody();
    }

    String login(String name, String pass) {
        return text(
                ok("POST", "/auth/login", map("username", name, "password", pass), null)
                        .get("token"));
    }

    List<Map<String, Object>> rows(Map<String, Object> state, String key) {
        return (List<Map<String, Object>>) state.get(key);
    }

    Map<String, Object> byId(Map<String, Object> state, String key, long id) {
        return rows(state, key).stream()
                .filter(r -> number(r.get("id")) == id)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void customerServiceUsesTheSignedInAccountForLiveQueries() {
        String admin = login("admin", "Admin@123");
        String care = login("care", "Care@123");
        String path = "/ai/service-chat";
        var bedQuestion = map("question", "现在有几张空床？", "role", "reception");
        var beds = ok("POST", path, bedQuestion, admin);
        long count =
                rows(ok("GET", "/state", null, admin), "beds").stream()
                        .filter(bed -> "空闲".equals(bed.get("status")))
                        .count();
        assertTrue(text(beds.get("answer")).contains(count + " 张空床"));
        assertEquals("床位示意图", beds.get("page"));
        assertNull(ok("POST", path, bedQuestion, care).get("page"));
        assertEquals(401, request("POST", path, bedQuestion, null).getStatusCode().value());
        assertEquals(
                400,
                request("POST", path, map("question", "空床", "role", "ADMIN"), care)
                        .getStatusCode()
                        .value());
        for (String token : List.of(admin, care)) {
            var state = ok("GET", "/state?includeCareRecords=false", null, token);
            var records = ok("POST", path, map("question", "今天有几条护理记录？", "role", "nursing"), token);
            assertEquals("护理记录", records.get("page"));
            assertTrue(
                    text(records.get("answer"))
                            .contains(state.get("todayCareRecordCount") + " 条护理记录"));
        }
        var lunch = ok("POST", path, map("question", "周一午餐吃什么？", "role", "meals"), admin);
        assertEquals("system", lunch.get("source"));
        assertEquals("膳食管理", lunch.get("page"));
        assertTrue(text(lunch.get("answer")).contains("周一的菜单\n午餐"));
        var history = List.of(map("role", "assistant", "content", lunch.get("answer")));
        var next =
                ok(
                        "POST",
                        path,
                        map("question", "那周二呢？", "history", history, "role", "meals"),
                        admin);
        assertEquals("system", next.get("source"));
        assertTrue(text(next.get("answer")).startsWith("周二的菜单\n午餐"));
        assertFalse(text(next.get("answer")).contains("早餐"));
        var dinner =
                ok(
                        "POST",
                        path,
                        map("question", "那晚餐呢？", "history", history, "role", "meals"),
                        admin);
        assertTrue(text(dinner.get("answer")).startsWith("周一的菜单\n晚餐"));
    }

    /** 覆盖完整业务流程与权限：入住、调床、购买、护理、续费、外出、退住。 */
    @Test
    void completeBusinessWorkflowAndPermissions() {
        assertEquals(401, request("GET", "/state", null, null).getStatusCode().value());
        assertEquals(
                401,
                request("POST", "/auth/login", map("username", "admin", "password", "wrong"), null)
                        .getStatusCode()
                        .value());
        String admin = login("admin", "Admin@123"), care = login("care", "Care@123");
        Map<String, Object> state = ok("GET", "/state", null, admin);
        assertEquals(24, rows(state, "beds").size());
        assertFalse(rows(state, "users").get(0).containsKey("passwordHash"));
        Map<String, Object> careState = ok("GET", "/state", null, care);
        assertEquals(4, rows(careState, "customers").size());
        assertTrue(
                rows(careState, "customers").stream().allMatch(c -> number(c.get("userId")) == 2));
        assertEquals(
                403,
                request(
                                "POST",
                                "/foods",
                                map("foodName", "test", "foodType", "主食", "price", 10),
                                care)
                        .getStatusCode()
                        .value());
        LocalDate now = LocalDate.now();
        Map<String, Object> customer =
                map(
                        "customerName",
                        "流程测试长者",
                        "customerAge",
                        75,
                        "customerSex",
                        "女",
                        "idcard",
                        "320102195105158888",
                        "checkinDate",
                        now.toString(),
                        "expirationDate",
                        now.plusYears(1).toString(),
                        "contactTel",
                        "13912345678",
                        "bedId",
                        13,
                        "userId",
                        2);
        Map<String, Object> created = ok("POST", "/customers", customer, admin);
        long cid = number(created.get("id"));
        assertEquals(
                400,
                request(
                                "POST",
                                "/customers",
                                map(
                                        "customerName",
                                        "占床测试",
                                        "customerAge",
                                        75,
                                        "customerSex",
                                        "男",
                                        "idcard",
                                        "320102195105158887",
                                        "checkinDate",
                                        now.toString(),
                                        "expirationDate",
                                        now.plusYears(1).toString(),
                                        "contactTel",
                                        "13912345678",
                                        "bedId",
                                        13),
                                admin)
                        .getStatusCode()
                        .value());
        ok("POST", "/customers/" + cid + "/transfer", map("bedId", 14, "reason", "希望园景"), admin);
        state = ok("GET", "/state", null, admin);
        assertEquals("空闲", byId(state, "beds", 13).get("status"));
        assertEquals("有人", byId(state, "beds", 14).get("status"));
        assertEquals(
                2,
                rows(state, "bedHistory").stream()
                        .filter(h -> number(h.get("customerId")) == cid)
                        .count());
        Map<String, Object> purchased =
                ok(
                        "POST",
                        "/services",
                        map(
                                "customerId",
                                cid,
                                "itemId",
                                2,
                                "nurseNumber",
                                3,
                                "buyTime",
                                now.toString(),
                                "maturityTime",
                                now.plusMonths(1).toString()),
                        admin);
        long serviceId = number(purchased.get("id"));
        assertEquals(
                409,
                request(
                                "POST",
                                "/services",
                                map(
                                        "customerId",
                                        cid,
                                        "itemId",
                                        2,
                                        "nurseNumber",
                                        3,
                                        "buyTime",
                                        now.toString(),
                                        "maturityTime",
                                        now.plusMonths(1).toString()),
                                admin)
                        .getStatusCode()
                        .value());
        var record =
                ok(
                        "POST",
                        "/care-records",
                        map(
                                "customerId",
                                cid,
                                "itemId",
                                2,
                                "serviceId",
                                serviceId,
                                "nursingTime",
                                LocalDateTime.now()
                                        .minusMinutes(1)
                                        .withSecond(0)
                                        .withNano(0)
                                        .toString(),
                                "nursingContent",
                                "已完成健康监测",
                                "nursingCount",
                                2),
                        care);
        assertEquals(2, number(record.get("userId")));
        assertEquals(
                400,
                request(
                                "POST",
                                "/care-records",
                                map(
                                        "customerId",
                                        cid,
                                        "itemId",
                                        2,
                                        "nursingTime",
                                        LocalDateTime.now().toString(),
                                        "nursingContent",
                                        "过量",
                                        "nursingCount",
                                        2),
                                care)
                        .getStatusCode()
                        .value());
        state = ok("GET", "/state", null, admin);
        assertEquals(1, number(byId(state, "services", serviceId).get("nurseNumber")));
        assertEquals(
                403,
                request(
                                "POST",
                                "/care-records",
                                map(
                                        "customerId",
                                        2,
                                        "itemId",
                                        1,
                                        "nursingTime",
                                        LocalDateTime.now().toString(),
                                        "nursingContent",
                                        "越权",
                                        "nursingCount",
                                        1),
                                care)
                        .getStatusCode()
                        .value());
        ok(
                "POST",
                "/services/" + serviceId + "/renew",
                map("nurseNumber", 5, "maturityTime", now.plusMonths(2).toString()),
                admin);
        assertEquals(
                6,
                number(
                        byId(ok("GET", "/state", null, admin), "services", serviceId)
                                .get("nurseNumber")));
        var outing =
                ok(
                        "POST",
                        "/outings",
                        map(
                                "customerId",
                                cid,
                                "outgoingReason",
                                "家属探访",
                                "outgoingTime",
                                now.toString(),
                                "expectedReturnTime",
                                now.plusDays(1).toString(),
                                "escorted",
                                "李女士",
                                "relation",
                                "女儿",
                                "escortedTel",
                                "13912345678"),
                        care);
        long oid = number(outing.get("id"));
        assertEquals(
                403,
                request("POST", "/outings/" + oid + "/approve", map("approved", true), care)
                        .getStatusCode()
                        .value());
        ok("POST", "/outings/" + oid + "/approve", map("approved", true), admin);
        assertEquals("外出", byId(ok("GET", "/state", null, admin), "beds", 14).get("status"));
        assertEquals(
                400,
                request("POST", "/outings/" + oid + "/approve", map("approved", true), admin)
                        .getStatusCode()
                        .value());
        ok("POST", "/outings/" + oid + "/return", map("actualReturnTime", now.toString()), care);
        assertEquals("有人", byId(ok("GET", "/state", null, admin), "beds", 14).get("status"));
        var application =
                ok(
                        "POST",
                        "/checkouts",
                        map(
                                "customerId",
                                cid,
                                "retreatTime",
                                now.toString(),
                                "retreatType",
                                "正常退住",
                                "retreatReason",
                                "回家养老"),
                        care);
        ok(
                "POST",
                "/checkouts/" + application.get("id") + "/approve",
                map("approved", true),
                admin);
        state = ok("GET", "/state", null, admin);
        assertEquals("退住", byId(state, "customers", cid).get("status"));
        assertEquals("空闲", byId(state, "beds", 14).get("status"));
        assertEquals(
                400,
                request(
                                "POST",
                                "/care-records",
                                map(
                                        "customerId",
                                        cid,
                                        "itemId",
                                        2,
                                        "nursingTime",
                                        LocalDateTime.now().toString(),
                                        "nursingContent",
                                        "退住不可护理",
                                        "nursingCount",
                                        1),
                                care)
                        .getStatusCode()
                        .value());
        var nextCustomer = new LinkedHashMap<>(customer);
        nextCustomer.put("customerName", "床位复用测试");
        nextCustomer.put("idcard", "320102195105158886");
        nextCustomer.put("bedId", 14);
        ok("POST", "/customers", nextCustomer, admin);
        ok("DELETE", "/customers/" + cid, null, admin);
        assertEquals(
                "有人",
                byId(ok("GET", "/state", null, admin), "beds", 14).get("status"),
                "删除已退住客户不能释放后来客户的床位");
        ok("POST", "/auth/logout", Map.of(), care);
        assertEquals(401, request("GET", "/state", null, care).getStatusCode().value());
    }

    /** 验证护理级别级联、膳食维护和申请撤回。 */
    @Test
    void levelCascadeMealMaintenanceAndWithdrawal() {
        String admin = login("admin", "Admin@123"), care = login("care", "Care@123");
        var state = ok("GET", "/state", null, admin);
        long customer = 7;
        assertTrue(
                rows(state, "services").stream()
                        .anyMatch(
                                s ->
                                        number(s.get("customerId")) == customer
                                                && number(s.get("levelId")) == 1));
        ok("POST", "/customers/7/level", map("levelId", null), admin);
        assertTrue(
                rows(ok("GET", "/state", null, admin), "services").stream()
                        .noneMatch(
                                s ->
                                        number(s.get("customerId")) == customer
                                                && number(s.get("levelId")) == 1));
        var food =
                ok(
                        "POST",
                        "/foods",
                        map("foodName", "测试银耳羹", "foodType", "甜品", "price", 12, "isHalal", 0),
                        admin);
        var meal =
                ok(
                        "POST",
                        "/meals",
                        map(
                                "foodId",
                                food.get("id"),
                                "weekDay",
                                "周一",
                                "mealType",
                                1,
                                "taste",
                                "少糖"),
                        admin);
        assertEquals(
                400,
                request("DELETE", "/foods/" + food.get("id"), null, admin).getStatusCode().value());
        ok("DELETE", "/meals/" + meal.get("id"), null, admin);
        ok("DELETE", "/foods/" + food.get("id"), null, admin);
        var outing =
                ok(
                        "POST",
                        "/outings",
                        map(
                                "customerId",
                                10,
                                "outgoingReason",
                                "散步",
                                "outgoingTime",
                                LocalDate.now().toString(),
                                "expectedReturnTime",
                                LocalDate.now().toString(),
                                "escorted",
                                "家属",
                                "relation",
                                "家属",
                                "escortedTel",
                                "13912345678"),
                        care);
        ok("DELETE", "/outings/" + outing.get("id"), null, care);
        assertTrue(
                rows(ok("GET", "/state", null, admin), "outings").stream()
                        .noneMatch(s -> number(s.get("id")) == number(outing.get("id"))));
        var reservation =
                ok(
                        "POST",
                        "/checkouts",
                        map(
                                "customerId",
                                7,
                                "retreatTime",
                                LocalDate.now().toString(),
                                "retreatType",
                                2,
                                "retreatReason",
                                "短期居家休养"),
                        care);
        ok(
                "POST",
                "/checkouts/" + reservation.get("id") + "/approve",
                map("approved", true),
                admin);
        state = ok("GET", "/state", null, admin);
        assertEquals("保留床位", byId(state, "customers", 7).get("status"));
        assertEquals("有人", byId(state, "beds", 7).get("status"));
    }
}
