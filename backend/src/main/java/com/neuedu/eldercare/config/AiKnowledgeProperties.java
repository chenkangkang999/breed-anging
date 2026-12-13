package com.neuedu.eldercare.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 知识库 RAG 配置项（前缀 eldercare.ai.knowledge）。
 *
 * <p>文档放在 classpath 的 knowledge/*.md，分块后经本地 bge-small-zh 向量化写入 Qdrant，提问时按语义相似度检索注入提示词。
 */
@ConfigurationProperties(prefix = "eldercare.ai.knowledge")
public record AiKnowledgeProperties(
        boolean enabled,
        String qdrantUrl,
        String collection,
        int topK,
        double minScore,
        int chunkSize,
        boolean rebuildOnEmpty) {

    /** 构造绑定时的兜底默认值。 */
    public AiKnowledgeProperties {
        if (qdrantUrl == null || qdrantUrl.isBlank()) {
            qdrantUrl = "http://127.0.0.1:6333";
        }
        if (collection == null || collection.isBlank()) {
            collection = "eldercare_knowledge";
        }
        if (topK <= 0) {
            topK = 3;
        }
        if (minScore <= 0) {
            minScore = 0.35;
        }
        if (chunkSize <= 0) {
            chunkSize = 500;
        }
    }
}
