package com.neuedu.eldercare;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.neuedu.eldercare.dao.Database;
import com.neuedu.eldercare.dao.PayOrderDao;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.Map;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.datasource.url=jdbc:h2:mem:payment-authorization;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            "eldercare.auth.demo-enabled=true",
            "eldercare.pay.app-id="
        })
class PaymentAuthorizationIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired Database database;

    @Test
    void restrictsPaymentOrdersToTheirOwnerAndPreservesPaidStatus() {
        var owner = login("admin", "Admin@123");
        var caregiver = login("care", "Care@123");
        var created =
                request(
                        HttpMethod.POST,
                        "/users",
                        Map.of(
                                "username", "payment_test_admin",
                                "nickname", "缴费权限测试",
                                "role", "ADMIN",
                                "phoneNumber", "13900000000",
                                "password", "Payment-test-password"),
                        owner.get("token").asText());
        assertEquals(200, created.getStatusCode().value());
        var otherAdmin = login("payment_test_admin", "Payment-test-password");

        String orderNo = "PY-PAYMENT-TEST";
        var orders = new PayOrderDao(database);
        orders.insert(
                Map.of(
                        "orderNo", orderNo,
                        "userId", owner.get("user").get("id").asLong(),
                        "subject", "缴费权限测试",
                        "amount", 8,
                        "status", "CREATED"));
        assertEquals(1, orders.markPaid(orderNo, "TEST-TRADE", "2026-01-01T12:00:00"));
        assertEquals(0, orders.markClosed(orderNo));

        String orderPath = "/pay/orders/" + orderNo;
        for (HttpMethod method : new HttpMethod[] {HttpMethod.GET, HttpMethod.DELETE}) {
            assertEquals(401, request(method, orderPath, null, null).getStatusCode().value());
            assertEquals(401, request(method, orderPath, null, "invalid").getStatusCode().value());
            assertEquals(
                    403,
                    request(method, orderPath, null, caregiver.get("token").asText())
                            .getStatusCode()
                            .value());
            assertEquals(
                    404,
                    request(method, orderPath, null, otherAdmin.get("token").asText())
                            .getStatusCode()
                            .value());
        }
        var response = request(HttpMethod.GET, orderPath, null, owner.get("token").asText());
        assertEquals(200, response.getStatusCode().value());
        assertEquals("PAID", response.getBody().get("status").asText());
        assertEquals(
                400,
                request(HttpMethod.DELETE, orderPath, null, owner.get("token").asText())
                        .getStatusCode()
                        .value());
    }

    private JsonNode login(String username, String password) {
        var response =
                request(
                        HttpMethod.POST,
                        "/auth/login",
                        Map.of("username", username, "password", password),
                        null);
        assertEquals(200, response.getStatusCode().value());
        return response.getBody();
    }

    private ResponseEntity<JsonNode> request(
            HttpMethod method, String path, Map<String, Object> body, String token) {
        var headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        return http.exchange("/api" + path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }
}
