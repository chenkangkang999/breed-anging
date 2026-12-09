package com.neuedu.eldercare;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 颐养中心管理系统 —— 应用启动入口。
 *
 * <p>{@link SpringBootApplication} 会开启组件扫描、自动配置和属性注入，
 * 由本类的 {@link #main} 方法启动内嵌 Tomcat 并对外提供 HTTP 服务。
 */
@SpringBootApplication
public class EldercareApplication {

    /** 程序入口：启动 Spring Boot 应用上下文。 */
    public static void main(String[] args) {
        SpringApplication.run(EldercareApplication.class, args);
    }
}
