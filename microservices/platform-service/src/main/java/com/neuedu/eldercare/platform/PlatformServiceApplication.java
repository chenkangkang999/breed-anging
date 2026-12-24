package com.neuedu.eldercare.platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 平台域微服务启动类（综合实训4）。
 *
 * <p>从单体后端拆分出来的平台聚合服务：工作台状态快照（/api/state，聚合各业务域数据）、
 * 健康检查（/api/health）与操作审计（/api/audit）。独立进程、独立端口（8088），注册到 Nacos。</p>
 */
@SpringBootApplication
public class PlatformServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PlatformServiceApplication.class, args);
    }
}
