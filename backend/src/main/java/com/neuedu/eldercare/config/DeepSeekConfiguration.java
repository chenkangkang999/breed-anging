package com.neuedu.eldercare.config;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * DeepSeek 配置：读取 eldercare.deepseek.* 配置并注册客户端 Bean。
 */
@Configuration
public class DeepSeekConfiguration {

    @Bean
    public DeepSeekClient deepSeekClient(
            @Value("${eldercare.deepseek.api-key}") String apiKey,
            @Value("${eldercare.deepseek.base-url}") String baseUrl,
            @Value("${eldercare.deepseek.model}") String model,
            ObjectMapper json) {
        return new DeepSeekClient(apiKey, baseUrl, model, json);
    }
}
