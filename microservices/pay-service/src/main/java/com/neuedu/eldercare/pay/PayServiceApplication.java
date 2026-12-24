package com.neuedu.eldercare.pay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 缴费域微服务启动类（综合实训4）。
 *
 * <p>从单体后端拆分出来的在线缴费服务：对接支付宝沙箱的电脑网站支付。
 * 独立进程、独立端口（8087），注册到 Nacos，由网关按 /api/pay/** 转发进来。</p>
 */
@SpringBootApplication
public class PayServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PayServiceApplication.class, args);
    }
}
