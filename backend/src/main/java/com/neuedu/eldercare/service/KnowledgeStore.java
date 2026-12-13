package com.neuedu.eldercare.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.config.AiKnowledgeProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 知识库 RAG 存储：把 classpath 下的 knowledge/*.md 文档分块， 经本地 bge-small-zh 向量化后写入 Qdrant，提问时按语义检索注入提示词。
 *
 * <p>知识内容全部来自 Markdown 文档（可随时改文档重建索引），不再写死在代码里。 Qdrant / embedding 不可用时静默降级，返回空结果。
 */
public class KnowledgeStore {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeStore.class);
    private static final Duration QDRANT_TIMEOUT = Duration.ofSeconds(10);
    private static final int EMBED_BATCH = 32;

    /** 一个知识分块：属于哪篇文档、哪个小节、正文是什么。 */
    public record Chunk(String doc, String section, String text, int idx) {}

    /** 一次检索命中的知识分块。 */
    public record Hit(String doc, String section, String text, double score) {}

    private final AiKnowledgeProperties props;
    private final EmbeddingClient embedding;
    private final ObjectMapper json;
    private final HttpClient http;
    private final List<Resource> documents;
    private volatile List<Chunk> cache = List.of();
    private volatile boolean collectionChecked;

    public KnowledgeStore(
            AiKnowledgeProperties props,
            EmbeddingClient embedding,
            ObjectMapper json,
            List<Resource> documents) {
        this.props = props;
        this.embedding = embedding;
        this.json = json;
        this.documents = documents;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    /** 用问题在知识库中检索最相关的分块（按相似度降序）。 */
    public List<Hit> search(String question) {
        if (!props.enabled()) {
            return List.of();
        }
        try {
            ensureCollection();
            // 知识库是空的（比如新机器第一次启动）：按配置自动重建索引，开箱即用
            if (countPoints() == 0 && props.rebuildOnEmpty()) {
                rebuild();
            }
            List<float[]> vectors = embedding.embed(List.of(question));
            if (vectors == null || vectors.isEmpty()) {
                return List.of();
            }
            JsonNode root =
                    postJson(
                            props.qdrantUrl()
                                    + "/collections/"
                                    + props.collection()
                                    + "/points/search",
                            Map.of(
                                    "vector", toList(vectors.get(0)),
                                    "limit", props.topK(),
                                    "with_payload", true));
            List<Hit> hits = new ArrayList<>();
            for (JsonNode hit : root.path("result")) {
                if (hit.path("score").asDouble() < props.minScore()) {
                    continue;
                }
                JsonNode payload = hit.path("payload");
                hits.add(
                        new Hit(
                                payload.path("doc").asText(""),
                                payload.path("section").asText(""),
                                payload.path("text").asText(""),
                                hit.path("score").asDouble()));
            }
            return hits;
        } catch (Exception e) {
            log.warn("知识库检索失败: {}", e.toString());
            return List.of();
        }
    }

    /** 重新解析全部 Markdown 文档并重建向量索引，返回分块数；失败返回 0。 */
    public synchronized int rebuild() {
        List<Chunk> chunks = loadDocuments();
        if (chunks.isEmpty()) {
            return 0;
        }
        try {
            ensureCollection();
            int stored = 0;
            // 向量化服务单次最多处理 EMBED_BATCH 条，分块多时按批处理
            for (int from = 0; from < chunks.size(); from += EMBED_BATCH) {
                int to = Math.min(from + EMBED_BATCH, chunks.size());
                List<String> texts = new ArrayList<>();
                for (int i = from; i < to; i++) {
                    texts.add(chunks.get(i).text());
                }
                List<float[]> vectors = embedding.embed(texts);
                if (vectors == null || vectors.size() != texts.size()) {
                    log.warn("知识库重建中止：embedding 服务不可用");
                    return 0;
                }
                List<Map<String, Object>> points = new ArrayList<>();
                for (int i = 0; i < texts.size(); i++) {
                    Chunk chunk = chunks.get(from + i);
                    points.add(
                            Map.of(
                                    "id", UUID.randomUUID().toString(),
                                    "vector", toList(vectors.get(i)),
                                    "payload",
                                            Map.of(
                                                    "doc", chunk.doc(),
                                                    "section", chunk.section(),
                                                    "text", chunk.text(),
                                                    "idx", chunk.idx())));
                }
                putJson(
                        props.qdrantUrl()
                                + "/collections/"
                                + props.collection()
                                + "/points?wait=true",
                        Map.of("points", points));
                stored += points.size();
            }
            cache = chunks;
            log.info("知识库重建完成：{} 篇文档、{} 个分块", documentNames().size(), stored);
            return stored;
        } catch (Exception e) {
            log.warn("知识库重建失败: {}", e.toString());
            return 0;
        }
    }

    /** 各文档名与分块数（供管理界面展示）。 */
    public List<Map<String, Object>> documents() {
        List<Map<String, Object>> result = new ArrayList<>();
        Map<String, Long> counts = new java.util.HashMap<>();
        List<Chunk> chunks = cache.isEmpty() ? loadDocuments() : cache;
        for (Chunk chunk : chunks) {
            counts.merge(chunk.doc(), 1L, Long::sum);
        }
        for (String name : documentNames()) {
            result.add(Map.of("doc", name, "chunks", counts.getOrDefault(name, 0L)));
        }
        return result;
    }

    /** 解析全部文档并按大小分块（不调用 embedding，可离线执行）。 */
    List<Chunk> loadDocuments() {
        List<Chunk> all = new ArrayList<>();
        for (Resource resource : documents) {
            try {
                String name = resource.getFilename() == null ? "文档" : resource.getFilename();
                String content =
                        new String(
                                resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                all.addAll(chunk(name, content, props.chunkSize()));
            } catch (Exception e) {
                log.warn("知识文档读取失败 {}: {}", resource, e.toString());
            }
        }
        return all;
    }

    /** 把一篇 Markdown 按段落打包成分块：超长段落按大小截断， 每个分块记录所属小节（最近的标题）。 */
    static List<Chunk> chunk(String doc, String markdown, int chunkSize) {
        List<Chunk> out = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        String section = "";
        int idx = 0;
        // 1. 按空行把文档切成段落，逐个检查
        for (String raw : markdown.split("\\n\\s*\\n")) {
            String paragraph = raw.strip();
            if (paragraph.isEmpty()) {
                continue;
            }
            // 2. 遇到标题就更新当前小节，标题本身也作为上下文留在分块里
            if (paragraph.startsWith("#")) {
                section = paragraph.replaceAll("^#+\\s*", "").strip();
            }
            // 3. 超长段落先硬切，再逐个塞进当前分块
            for (String part : splitLong(paragraph, chunkSize)) {
                // 4. 当前分块装不下了就落袋，开一个新分块（贪心打包，不回头）
                if (buffer.length() > 0 && buffer.length() + part.length() + 1 > chunkSize) {
                    out.add(new Chunk(doc, section, buffer.toString(), idx++));
                    buffer.setLength(0);
                }
                if (buffer.length() > 0) {
                    buffer.append('\n');
                }
                buffer.append(part);
            }
        }
        // 5. 收尾：最后一个不满的分块也要保存
        if (buffer.length() > 0) {
            out.add(new Chunk(doc, section, buffer.toString(), idx));
        }
        return out;
    }

    /** 超长段落按字符数硬切，保证单个分块不超限。 */
    private static List<String> splitLong(String text, int size) {
        if (text.length() <= size) {
            return List.of(text);
        }
        List<String> parts = new ArrayList<>();
        int from = 0;
        while (from < text.length()) {
            int to = Math.min(from + size, text.length());
            parts.add(text.substring(from, to));
            from = to;
        }
        return parts;
    }

    private List<String> documentNames() {
        List<String> names = new ArrayList<>();
        for (Resource resource : documents) {
            if (resource.getFilename() != null) {
                names.add(resource.getFilename());
            }
        }
        return names;
    }

    private long countPoints() throws Exception {
        JsonNode root =
                sendJson(
                        HttpRequest.newBuilder()
                                .uri(
                                        URI.create(
                                                props.qdrantUrl()
                                                        + "/collections/"
                                                        + props.collection()))
                                .timeout(QDRANT_TIMEOUT)
                                .GET()
                                .build());
        return root.path("result").path("points_count").asLong(0);
    }

    /** 首次读写前确保 Qdrant 集合存在（同参数重复 PUT 是幂等的）。 */
    private void ensureCollection() {
        if (collectionChecked) {
            return;
        }
        try {
            putJson(
                    props.qdrantUrl() + "/collections/" + props.collection(),
                    Map.of("vectors", Map.of("size", embedding.dim(), "distance", "Cosine")));
            collectionChecked = true;
        } catch (Exception e) {
            log.warn("知识库集合初始化失败（Docker 未启动？）: {}", e.toString());
        }
    }

    private JsonNode putJson(String url, Map<String, Object> body) throws Exception {
        return sendJson(
                HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(QDRANT_TIMEOUT)
                        .header("Content-Type", "application/json")
                        .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                        .build());
    }

    private JsonNode postJson(String url, Map<String, Object> body) throws Exception {
        return sendJson(
                HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(QDRANT_TIMEOUT)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                        .build());
    }

    private JsonNode sendJson(HttpRequest request) throws Exception {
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
