package com.neuedu.eldercare.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI 记忆系统配置项（前缀 eldercare.ai.memory）。
 *
 * <p>配置写在 classpath:application-ai.properties（无密钥，可提交）；
 * 文件缺失或未配时使用这里的兜底默认值，保证本地开箱即用。
 */
@ConfigurationProperties(prefix = "eldercare.ai.memory")
public record AiMemoryProperties(
        boolean enabled,
        String redisHost,
        int redisPort,
        int historyKeep,
        int historyTtlDays,
        String qdrantUrl,
        String collection,
        int topK,
        double minScore,
        String embedUrl,
        int embedDim) {

    /** 构造绑定时的兜底默认值。 */
    public AiMemoryProperties {
        if (redisHost == null || redisHost.isBlank()) {
            redisHost = "127.0.0.1";
        }
        if (redisPort <= 0) {
            redisPort = 6379;
        }
        if (historyKeep <= 0) {
            historyKeep = 12;
        }
        if (historyTtlDays <= 0) {
            historyTtlDays = 7;
        }
        if (qdrantUrl == null || qdrantUrl.isBlank()) {
            qdrantUrl = "http://127.0.0.1:6333";
        }
        if (collection == null || collection.isBlank()) {
            collection = "eldercare_memories";
        }
        if (topK <= 0) {
            topK = 3;
        }
        if (minScore <= 0) {
            minScore = 0.4;
        }
        if (embedUrl == null || embedUrl.isBlank()) {
            embedUrl = "http://127.0.0.1:8001";
        }
        if (embedDim <= 0) {
            embedDim = 512;
        }
    }
}
