package com.neuedu.eldercare.meal;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 膳食域微服务启动类（综合实训4）。
 *
 * <p>从单体后端拆分出来的膳食管理服务：食品库、每周膳食安排、客户饮食偏好。
 * 独立进程、独立端口（8085），注册到 Nacos，
 * 由网关按 /api/foods/**、/api/meals/**、/api/preferences/** 转发进来。</p>
 */
@SpringBootApplication
public class MealServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MealServiceApplication.class, args);
    }
}
