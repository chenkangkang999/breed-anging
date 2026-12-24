package com.neuedu.eldercare.approval;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 审批域微服务启动类（综合实训4）。
 *
 * <p>从单体后端拆分出来的申请审批服务：外出申请、退住申请的提交/审批/撤回、外出回院登记。
 * 独立进程、独立端口（8086），注册到 Nacos，由网关按 /api/outings/**、/api/checkouts/** 转发进来。</p>
 */
@SpringBootApplication
public class ApprovalServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApprovalServiceApplication.class, args);
    }
}
