package com.example.hkoweather.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;

@Component
public class WeatherIntentModel {
    public record Intent(String kind, String first, String second) {}
    private static final Logger log = LoggerFactory.getLogger(WeatherIntentModel.class);
    private static final URI ENDPOINT = URI.create("https://discovery-api.intern-ai.org.cn/v1/chat/completions");
    private static final String INSTRUCTIONS = """
        你是香港天文台总站历史观测网页的只读问题分类器。只输出 JSON 对象，键为 kind、first、second。
        day 表示用户询问明确某一天的气温、湿度、气压或该天天气，first=YYYY-MM-DD。
        month 表示明确某月的温度概况、月均温或最高气温，first=YYYY-MM。
        compare 表示两个明确年月的月均温或最高温对比，first、second 均为 YYYY-MM。
        支持同一年、同一个月的省略表达，例如“2023和2024年7月哪个热”使用 2023-07 与 2024-07。
        source 是资料来源，favorite 是收藏操作帮助，help 是本站用法。
        无法确定日期、相对时间、预测、非香港总站、其他指标或无关问题用 unsupported。
        不猜年月日，不做计算，不回答天气，不编造观测。未使用的日期字段写空字符串。
        """;
    private final String key;
    private final String model;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Semaphore capacity = new Semaphore(2);

    public WeatherIntentModel(@Value("${HKO_AI_API_KEY:}") String key,
            @Value("${HKO_AI_MODEL:deepseek-v4.1-flash-1017}") String model, ObjectMapper json) {
        this.key = key;
        this.model = model;
        this.json = json;
    }

    public boolean configured() { return !key.isBlank(); }

    public Intent classify(String question) {
        if (!configured() || !capacity.tryAcquire()) return null;
        try {
            var body = Map.of("model",model,"messages",List.of(
                    Map.of("role","system","content",INSTRUCTIONS), Map.of("role","user","content",question)),
                    "stream",false,"max_tokens",1500);
            var request = HttpRequest.newBuilder(ENDPOINT).timeout(Duration.ofSeconds(35))
                    .header("Authorization","Bearer " + key).header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            var result = http.send(request,HttpResponse.BodyHandlers.ofString());
            if (result.statusCode() != 200) {
                log.warn("天气助手模型请求返回 HTTP {}",result.statusCode());
                return null;
            }
            String content = json.readTree(result.body()).path("choices").path(0).path("message").path("content").asText().strip();
            if (content.startsWith("```") && content.endsWith("```") && content.contains("\n")) {
                content = content.substring(content.indexOf('\n')+1,content.length()-3).strip();
            }
            JsonNode intent = json.readTree(content);
            if (intent == null || !intent.isObject()) return null;
            return new Intent(intent.path("kind").asText(""), intent.path("first").asText(""), intent.path("second").asText(""));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException ex) {
            log.warn("天气助手模型无法完成请求：{}",ex.getClass().getSimpleName());
            return null;
        } finally {
            capacity.release();
        }
    }
}
