package com.neuedu.eldercare.care;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 护理域微服务启动类（综合实训4）。
 *
 * <p>从单体后端拆分出来的护理管理服务：护理项目、护理级别、护理服务购买/续费、
 * 护理记录录入与查询。独立进程、独立端口（8084），注册到 Nacos，
 * 由网关按 /api/care-items/**、/api/care-levels/**、/api/services/**、/api/care-records/** 转发进来。</p>
 */
@SpringBootApplication
public class CareServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CareServiceApplication.class, args);
    }
}
