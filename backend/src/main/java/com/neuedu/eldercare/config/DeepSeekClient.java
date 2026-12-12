package com.neuedu.eldercare.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.ApiException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DeepSeek 大模型客户端：封装 OpenAI 兼容的 chat/completions 接口。
 *
 * <p>密钥从环境变量 DEEPSEEK_API_KEY 读取（见 application.properties 的 {@code eldercare.deepseek.*}
 * 配置段），不落盘、不写入代码。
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
        return complete(
                system,
                List.of(Map.of("role", "user", "content", user)),
                jsonMode,
                Duration.ofSeconds(90),
                null);
    }

    /** 用于前台交互的短回复，允许携带本轮对话的最近几条消息。 */
    public String reply(String system, List<Map<String, String>> conversation) {
        return complete(system, conversation, false, Duration.ofSeconds(15), 512);
    }

    private String complete(
            String system,
            List<Map<String, String>> conversation,
            boolean jsonMode,
            Duration timeout,
            Integer maxTokens) {
        if (!configured()) {
            throw new ApiException(503, "请先在环境变量中配置 DEEPSEEK_API_KEY");
        }
        try {
            List<Map<String, String>> messages = new ArrayList<>();
            messages.add(Map.of("role", "system", "content", system));
            messages.addAll(conversation);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("temperature", 0.2);
            body.put("stream", false);
            body.put("messages", messages);
            if ("deepseek-flash".equals(model)) {
                body.put("thinking", Map.of("type", "disabled"));
            }
            if (maxTokens != null) {
                body.put("max_tokens", maxTokens);
            }
            if (jsonMode) {
                body.put("response_format", Map.of("type", "json_object"));
            }
            HttpRequest request =
                    HttpRequest.newBuilder()
                            .uri(URI.create(baseUrl + "/chat/completions"))
                            .timeout(timeout)
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + apiKey)
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            json.writeValueAsString(body)))
                            .build();
            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = json.readTree(response.body());
            if (response.statusCode() != 200 || root.hasNonNull("error")) {
                throw new ApiException(502, "DeepSeek 调用失败（HTTP " + response.statusCode() + "）");
            }
            String content = root.path("choices").path(0).path("message").path("content").asText();
            if (content.isBlank()) {
                throw new ApiException(502, "DeepSeek 返回内容为空");
            }
            return content;
        } catch (ApiException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(502, "DeepSeek 请求已中断");
        } catch (Exception e) {
            throw new ApiException(502, "DeepSeek 暂时无法响应，请稍后重试");
        }
    }
}
