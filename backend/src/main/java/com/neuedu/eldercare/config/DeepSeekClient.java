package com.neuedu.eldercare.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.ApiException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DeepSeek 大模型客户端：封装 OpenAI 兼容的 chat/completions 接口。
 *
 * <p>密钥从环境变量 DEEPSEEK_API_KEY 读取（见 application.properties 的
 * {@code eldercare.deepseek.*} 配置段），不落盘、不写入代码。
 */
public class DeepSeekClient {

    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final ObjectMapper json;
    private final HttpClient http;

    public DeepSeekClient(String apiKey, String baseUrl, String model, ObjectMapper json) {
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.model = model;
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    }

    /** 是否已配置密钥。 */
    public boolean configured() {
        return apiKey != null && !apiKey.isBlank();
    }

    /**
     * 对话补全。
     *
     * @param system 系统提示词（设定角色与输出约束）
     * @param user 用户输入内容
     * @param jsonMode 是否强制 JSON 输出（response_format=json_object）
     * @return 模型回复文本
     */
    public String chat(String system, String user, boolean jsonMode) {
        if (!configured())
            throw new ApiException(503, "请先在环境变量中配置 DEEPSEEK_API_KEY");
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("temperature", 0.2);
            body.put("stream", false);
            body.put(
                    "messages",
                    List.of(
                            Map.of("role", "system", "content", system),
                            Map.of("role", "user", "content", user)));
            if (jsonMode) body.put("response_format", Map.of("type", "json_object"));
            HttpRequest request =
                    HttpRequest.newBuilder()
                            .uri(URI.create(baseUrl + "/chat/completions"))
                            .timeout(Duration.ofSeconds(90))
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + apiKey)
                            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                            .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = json.readTree(response.body());
            if (root.hasNonNull("error"))
                throw new ApiException(
                        502, "DeepSeek 调用失败：" + root.path("error").path("message").asText());
            String content =
                    root.path("choices").path(0).path("message").path("content").asText();
            if (content == null || content.isBlank())
                throw new ApiException(502, "DeepSeek 返回内容为空");
            return content;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(502, "DeepSeek 调用失败：" + e.getMessage());
        }
    }
}
