package com.neuedu.eldercare.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 微服务网关（综合实训4）
 *
 * <p>基于 Spring Cloud Gateway：所有请求先打到网关（8080 端口），
 * 网关根据 URL 路径把请求路由转发到 Nacos 注册中心里的对应微服务，
 * 调用方不需要知道微服务真实的地址和端口，实现统一入口。</p>
 */
@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
