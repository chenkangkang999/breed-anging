package com.neuedu.eldercare.customer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 客户域微服务启动类（综合实训4）。
 *
 * <p>从单体后端拆分出来的客户管理服务：入住登记、退住、调床、床位使用历史、
 * 外出登记等客户相关接口。独立进程、独立端口（8083），注册到 Nacos，
 * 由网关按 /api/customers/**、/api/bed-history/**、/api/auth/** 转发进来。</p>
 */
@SpringBootApplication
public class CustomerServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CustomerServiceApplication.class, args);
    }
}
