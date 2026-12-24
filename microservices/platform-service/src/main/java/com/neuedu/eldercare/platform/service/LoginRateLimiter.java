package com.neuedu.eldercare.platform.service;

import com.neuedu.eldercare.platform.ApiException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 登录限流器：按来源 IP 统计登录失败次数，防止暴力破解。
 *
 * <p>采用"滑动窗口 + 并发保护"思路：每个来源 IP 对应一个 {@link Window}，
 * 在窗口内累计失败次数（含正在校验中的请求），达到阈值即返回 429。
 * BCrypt 校验较重，因此在校验期间不持有锁，只用计数做预占。
 */
@Component
public class LoginRateLimiter {

    /** 窗口内允许的最大失败次数，默认 8。 */
    private final int maxFailures;

    /** 统计窗口时长（秒），默认 900（15 分钟）。 */
    private final int windowSeconds;

    /** 最多追踪的来源地址数量，防止内存被恶意填满，默认 4096。 */
    private final int maxAddresses;

    /** 时间源，便于测试注入固定时钟。 */
    private final Clock clock;

    /** 来源地址 -> 限流窗口。 */
    private final Map<String, Window> attempts = new HashMap<>();

    @Autowired
    public LoginRateLimiter(
            @Value("${eldercare.auth.login.max-failures:8}") int maxFailures,
            @Value("${eldercare.auth.login.window-seconds:900}") int windowSeconds,
            @Value("${eldercare.auth.login.max-addresses:4096}") int maxAddresses) {
        this(maxFailures, windowSeconds, maxAddresses, Clock.systemUTC());
    }

    public LoginRateLimiter(int maxFailures, int windowSeconds, int maxAddresses, Clock clock) {
        if (maxFailures < 1 || windowSeconds < 1 || maxAddresses < 1) {
            throw new IllegalArgumentException("Login rate-limit settings must be positive.");
        }
        this.maxFailures = maxFailures;
        this.windowSeconds = windowSeconds;
        this.maxAddresses = maxAddresses;
        this.clock = clock;
    }

    /**
     * 在限流保护下执行一次登录校验。
     *
     * @param address 来源 IP
     * @param verify  实际校验逻辑（内部会执行 BCrypt 比较）
     * @param <T>     校验返回值类型
     * @return 校验结果
     */
    public <T> T authenticate(String address, Supplier<T> verify) {
        Window window = reserve(address);
        boolean failed = false;
        try {
            return verify.get();
        } catch (ApiException e) {
            // 仅把"账号或密码错误 / 已停用"记为失败，参数错误等不算暴力破解
            failed = e.status == 401 || e.status == 403;
            throw e;
        } finally {
            complete(address, window, failed);
        }
    }

    /** 为来源地址预占一个并发槽位；若已达阈值则直接抛 429。 */
    private synchronized Window reserve(String address) {
        Instant now = clock.instant();
        // 清理已过期且无在途请求的窗口，避免内存持续增长
        attempts.values()
                .removeIf(window -> window.inFlight == 0 && !now.isBefore(window.expiresAt));
        Window window = attempts.get(address);
        if (window == null) {
            // 不为陌生地址驱逐尚未到期的封禁窗口，防止绕过限流
            if (attempts.size() >= maxAddresses) throw throttled();
            window = new Window(now.plusSeconds(windowSeconds));
            attempts.put(address, window);
        }
        // 在真正执行 BCrypt 前先预占，避免多个并发请求同时绕过阈值
        if ((long) window.failures + window.inFlight >= maxFailures) throw throttled();
        window.inFlight++;
        return window;
    }

    /** 请求结束后回收预占槽位，并按结果累计失败次数。 */
    private synchronized void complete(String address, Window window, boolean failed) {
        window.inFlight--;
        if (failed) window.failures++;
        // 无在途请求且（无失败或已过期）时移除窗口，释放内存
        if (window.inFlight == 0
                && (window.failures == 0 || !clock.instant().isBefore(window.expiresAt))) {
            attempts.remove(address, window);
        }
    }

    /** 构造 429 限流异常。 */
    private static ApiException throttled() {
        return new ApiException(429, "登录尝试过多，请稍后再试");
    }

    /** 单个来源地址的限流窗口：记录过期时间、失败次数和在途请求数。 */
    private static class Window {
        private final Instant expiresAt;
        private int failures;
        private int inFlight;

        private Window(Instant expiresAt) {
            this.expiresAt = expiresAt;
        }
    }
}
