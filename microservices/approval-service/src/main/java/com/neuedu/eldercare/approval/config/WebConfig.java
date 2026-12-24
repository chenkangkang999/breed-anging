package com.neuedu.eldercare.approval.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 应用配置：注册 CORS 规则与密码编码器 Bean。
 *
 * <p>密码使用 BCrypt 单向散列存储；CORS 允许本地开发端口跨域访问 /api/**，
 * 供前端开发服务器（Vite）联调使用。
 */
@Configuration(proxyBeanMethods = false)
public class WebConfig {

    /** 密码编码器：账号密码的加密与校验统一使用 BCrypt。 */
    @Bean
    BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** CORS 配置：允许本地开发端口访问 /api/**。 */
    @Bean
    WebMvcConfigurer webConfiguration() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/api/**")
                        .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                        .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                        .allowedHeaders("Authorization", "Content-Type");
            }
        };
    }
}
