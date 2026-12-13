package com.neuedu.eldercare.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.config.AiMemoryProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 本地 embedding 服务客户端。
 *
 * <p>对应 ai/embedding_server.py（bge-small-zh-v1.5，输出 512 维归一化向量）， 服务未启动时 embed 返回 null，由调用方自行降级。
 */
public class EmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingClient.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    private final String baseUrl;
    private final int dim;
    private final HttpClient http;
    private final ObjectMapper json;

    public EmbeddingClient(AiMemoryProperties props) {
        this(props, new ObjectMapper());
    }

    EmbeddingClient(AiMemoryProperties props, ObjectMapper mapper) {
        this.baseUrl = props.embedUrl();
        this.dim = props.embedDim();
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        this.json = mapper;
    }

    /** 向量维度（与 bge-small-zh-v1.5 一致）。 */
    public int dim() {
        return dim;
    }

    /**
     * 把多条文本转为归一化向量；任何失败都返回 null，不向上抛异常。
     *
     * @param texts 非空文本列表
     */
    public List<float[]> embed(List<String> texts) {
        try {
            HttpRequest request =
                    HttpRequest.newBuilder()
                            .uri(URI.create(baseUrl + "/embed"))
                            .timeout(TIMEOUT)
                            .header("Content-Type", "application/json")
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            json.writeValueAsString(Map.of("texts", texts))))
                            .build();
            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("embedding 服务返回 HTTP {}", response.statusCode());
                return null;
            }
            JsonNode root = json.readTree(response.body());
            List<float[]> vectors = new ArrayList<>();
            for (JsonNode node : root.path("vectors")) {
                float[] vector = new float[node.size()];
                for (int i = 0; i < vector.length; i++) {
                    vector[i] = (float) node.get(i).asDouble();
                }
                vectors.add(vector);
            }
            return vectors.isEmpty() ? null : vectors;
        } catch (Exception e) {
            log.warn("embedding 服务不可用（先启动 ai/embedding_server.py）: {}", e.toString());
            return null;
        }
    }
}
