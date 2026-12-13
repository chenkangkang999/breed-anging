package com.neuedu.eldercare.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.config.AiMemoryProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * AI 记忆系统（实训3 核心）：
 *
 * <ul>
 *   <li>短期记忆：按用户把最近对话写进 Redis（Docker 运行 + AOF 持久化， 数据存在 Redis 数据库里、落盘，不是 JVM 进程内存，后端重启不丢）；
 *   <li>长期记忆：LLM 从对话中抽取的稳定事实（忌口/习惯/约定等）经本地 bge-small-zh 向量化后写入 Qdrant，提问时按语义相似度召回注入提示词。
 * </ul>
 *
 * <p>Redis / Qdrant / embedding 任一不可用时全部静默降级，不影响院务问答主流程。
 */
public class MemoryStore {

    private static final Logger log = LoggerFactory.getLogger(MemoryStore.class);
    private static final Duration QDRANT_TIMEOUT = Duration.ofSeconds(8);

    private final AiMemoryProperties props;
    private final StringRedisTemplate redis;
    private final EmbeddingClient embedding;
    private final ObjectMapper json;
    private final HttpClient http;
    private volatile boolean collectionChecked;

    public MemoryStore(
            AiMemoryProperties props,
            StringRedisTemplate redis,
            EmbeddingClient embedding,
            ObjectMapper json) {
        this.props = props;
        this.redis = redis;
        this.embedding = embedding;
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    private boolean on() {
        return props.enabled();
    }

    private String chatKey(String userId) {
        return "eldercare:ai:chat:" + userId;
    }

    /** 取该用户最近对话（Redis 里的短期记忆），不可用时返回空列表。 */
    public List<Map<String, String>> history(String userId) {
        if (!on()) {
            return List.of();
        }
        try {
            List<String> raw = redis.opsForList().range(chatKey(userId), 0, -1);
            if (raw == null || raw.isEmpty()) {
                return List.of();
            }
            List<Map<String, String>> result = new ArrayList<>();
            for (String item : raw) {
                JsonNode node = json.readTree(item);
                String role = node.path("role").asText("");
                String content = node.path("content").asText("");
                if (!role.isEmpty() && !content.isEmpty()) {
                    result.add(Map.of("role", role, "content", content));
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("短期记忆读取失败（Redis 未启动？）: {}", e.toString());
            return List.of();
        }
    }

    /** 只清理当前账号、当前助手的近期聊天。 */
    public void clearHistory(String userId) {
        if (!on()) return;
        try {
            redis.delete(chatKey(userId));
        } catch (Exception e) {
            log.warn("近期聊天暂时无法清理，网页仍可重新开始");
        }
    }

    /** 追加一轮对话，只保留最近 N 条，并设置保留天数（AOF 已落盘，重启不丢）。 */
    public void remember(String userId, String role, String content) {
        if (!on()) {
            return;
        }
        try {
            String key = chatKey(userId);
            redis.opsForList()
                    .rightPush(
                            key, json.writeValueAsString(Map.of("role", role, "content", content)));
            redis.opsForList().trim(key, -props.historyKeep(), -1);
            redis.expire(key, Duration.ofDays(props.historyTtlDays()));
        } catch (Exception e) {
            log.warn("短期记忆写入失败: {}", e.toString());
        }
    }

    /** 用当前问题在长期记忆中按语义检索与 TA 相关的事实。 */
    public List<String> recall(String userId, String question) {
        if (!on()) {
            return List.of();
        }
        try {
            ensureCollection();
            List<float[]> vectors = embedding.embed(List.of(question));
            if (vectors == null || vectors.isEmpty()) {
                return List.of();
            }
            Map<String, Object> body =
                    Map.of(
                            "vector", toList(vectors.get(0)),
                            "limit", props.topK(),
                            "with_payload", true,
                            "filter",
                                    Map.of(
                                            "must",
                                            List.of(
                                                    Map.of(
                                                            "key",
                                                            "userId",
                                                            "match",
                                                            Map.of("value", userId)))));
            JsonNode root =
                    postJson(
                            props.qdrantUrl()
                                    + "/collections/"
                                    + props.collection()
                                    + "/points/search",
                            body);
            List<String> facts = new ArrayList<>();
            for (JsonNode hit : root.path("result")) {
                if (hit.path("score").asDouble() < props.minScore()) {
                    continue;
                }
                String text = hit.path("payload").path("text").asText("");
                if (!text.isBlank()) {
                    facts.add(text);
                }
            }
            return facts;
        } catch (Exception e) {
            log.warn("长期记忆检索失败: {}", e.toString());
            return List.of();
        }
    }

    /** 把 LLM 抽取的事实向量化后写入 Qdrant（长期记忆）。 */
    public void rememberFacts(String userId, List<String> facts) {
        if (!on() || facts == null || facts.isEmpty()) {
            return;
        }
        try {
            ensureCollection();
            List<float[]> vectors = embedding.embed(facts);
            if (vectors == null || vectors.size() != facts.size()) {
                return;
            }
            List<Map<String, Object>> points = new ArrayList<>();
            for (int i = 0; i < facts.size(); i++) {
                points.add(
                        Map.of(
                                "id", UUID.randomUUID().toString(),
                                "vector", toList(vectors.get(i)),
                                "payload",
                                        Map.of(
                                                "userId", userId,
                                                "text", facts.get(i),
                                                "ts", Instant.now().toString())));
            }
            putJson(
                    props.qdrantUrl() + "/collections/" + props.collection() + "/points?wait=true",
                    Map.of("points", points));
        } catch (Exception e) {
            log.warn("长期记忆写入失败: {}", e.toString());
        }
    }

    /** 首次读写前确保 Qdrant 集合存在（同参数重复 PUT 是幂等的）。 */
    private void ensureCollection() {
        if (collectionChecked) {
            return;
        }
        try {
            putJson(
                    props.qdrantUrl() + "/collections/" + props.collection(),
                    Map.of("vectors", Map.of("size", props.embedDim(), "distance", "Cosine")));
            collectionChecked = true;
        } catch (Exception e) {
            log.warn("Qdrant 集合初始化失败（Docker 未启动？）: {}", e.toString());
        }
    }

    private JsonNode putJson(String url, Map<String, Object> body) throws Exception {
        return send(
                HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(QDRANT_TIMEOUT)
                        .header("Content-Type", "application/json")
                        .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                        .build());
    }

    private JsonNode postJson(String url, Map<String, Object> body) throws Exception {
        return send(
                HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(QDRANT_TIMEOUT)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                        .build());
    }

    private JsonNode send(HttpRequest request) throws Exception {
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 300) {
            throw new IllegalStateException(
                    "Qdrant HTTP " + response.statusCode() + ": " + response.body());
        }
        return json.readTree(response.body());
    }

    private static List<Double> toList(float[] vector) {
        List<Double> values = new ArrayList<>(vector.length);
        for (float value : vector) {
            values.add((double) value);
        }
        return values;
    }
}
