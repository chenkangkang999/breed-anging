package com.neuedu.eldercare.customer.controller;

import static com.neuedu.eldercare.customer.dao.Database.map;

import com.neuedu.eldercare.customer.service.AccountService;
import com.neuedu.eldercare.customer.service.DemoAccounts;
import com.neuedu.eldercare.customer.service.LoginRateLimiter;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 登录与认证接口：登录、演示账号、当前用户与退出登录。
 */
@RestController
@RequestMapping("/api")
public class AuthController {

    private final AccountService accounts;
    private final LoginRateLimiter loginRateLimiter;
    private final DemoAccounts demoAccounts;

    public AuthController(
            AccountService accounts,
            LoginRateLimiter loginRateLimiter,
            DemoAccounts demoAccounts) {
        this.accounts = accounts;
        this.loginRateLimiter = loginRateLimiter;
        this.demoAccounts = demoAccounts;
    }

    /** 登录：在限流保护下调用登录服务。 */
    @PostMapping("/auth/login")
    Object login(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        // 业务端口为内部端口，网关用连接地址覆盖此请求头。
        String gatewayClient = request.getHeader("X-Eldercare-Client");
        String address = gatewayClient == null ? request.getRemoteAddr() : gatewayClient;
        return loginRateLimiter.authenticate(address, () -> accounts.login(body));
    }

    /** 返回演示账号配置（禁用缓存）。 */
    @GetMapping("/auth/demo")
    ResponseEntity<?> demo() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(demoAccounts.configuration());
    }

    /** 返回当前登录用户信息（已去除密码哈希）。 */
    @GetMapping("/auth/me")
    Object me(@RequestHeader(value = "Authorization", required = false) String auth) {
        return accounts.safeUser(accounts.current(auth));
    }

    /** 退出登录。 */
    @PostMapping("/auth/logout")
    Object logout(@RequestHeader(value = "Authorization", required = false) String auth) {
        accounts.logout(auth);
        return map("message", "已退出登录");
    }
}
