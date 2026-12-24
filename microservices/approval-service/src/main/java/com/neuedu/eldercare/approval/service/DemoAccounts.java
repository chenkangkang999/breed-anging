package com.neuedu.eldercare.approval.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 演示账号管理：集中维护内置的管理员 / 健康管家演示账号。
 *
 * <p>演示账号仅在演示模式（{@code eldercare.auth.demo-enabled=true}）下启用；
 * 关闭演示模式后，这些固定密码会被禁止用于登录，以保证生产环境安全。
 */
@Component
public class DemoAccounts {

    /** 内置管理员演示密码。 */
    private static final String ADMIN_PASSWORD = "Admin@123";

    /** 内置健康管家演示密码。 */
    private static final String CARE_PASSWORD = "Care@123";

    /** 是否启用演示模式，来自配置项 {@code eldercare.auth.demo-enabled}，默认 true。 */
    private final boolean enabled;

    public DemoAccounts(@Value("${eldercare.auth.demo-enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * 判断给定密码是否为已被禁用的演示密码。
     *
     * <p>当演示模式关闭时，演示密码不允许再用于登录。
     */
    public boolean blocksPassword(String password) {
        return !enabled && (ADMIN_PASSWORD.equals(password) || CARE_PASSWORD.equals(password));
    }

    /** 返回演示账号的配置信息，供前端登录页展示演示账号入口。 */
    public Map<String, Object> configuration() {
        Map<String, ?> accounts =
                enabled
                        ? Map.of(
                                "ADMIN", Map.of("username", "admin", "password", ADMIN_PASSWORD),
                                "CARE", Map.of("username", "care", "password", CARE_PASSWORD))
                        : Map.of();
        return Map.of("enabled", enabled, "accounts", accounts);
    }
}
