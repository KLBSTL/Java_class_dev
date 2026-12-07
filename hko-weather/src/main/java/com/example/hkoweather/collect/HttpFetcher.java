package com.example.hkoweather.collect;

import com.example.hkoweather.config.CollectProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * 出站 HTTP 客户端：进程级限速（预留时间片）、超时、有限重试。
 */
@Component
public class HttpFetcher {

    private static final Logger log = LoggerFactory.getLogger(HttpFetcher.class);
    private static final String USER_AGENT =
            "hko-weather-coursework/1.0 (student project; manual collection)";

    private final CollectProperties props;
    private final HttpClient client;

    /** 上一次请求“预定”的发起时刻（纳米），用于保证最小间隔。 */
    private long lastRequestNanos = 0L;

    public HttpFetcher(CollectProperties props) {
        this.props = props;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.getConnectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public FetchResult fetch(String url) {
        int attempts = Math.max(1, props.getMaxAttempts());
        FetchException lastError = null;

        for (int attempt = 1; attempt <= attempts; attempt++) {
            awaitTurn(attempt - 1);
            long startedNanos = System.nanoTime();
            log.info("GET {}（第 {}/{} 次尝试）", url, attempt, attempts);
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofMillis(props.getRequestTimeoutMs()))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/csv,text/html;q=0.9,*/*;q=0.8")
                        .GET()
                        .build();

                HttpResponse<byte[]> response =
                        client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);

                int status = response.statusCode();
                byte[] body = response.body() == null ? new byte[0] : response.body();
                String contentType = response.headers().firstValue("Content-Type").orElse("");

                if (status >= 200 && status < 300) {
                    if (body.length > props.getMaxBodyBytes()) {
                        throw new FetchException("响应体过大：" + body.length + " 字节，上限 "
                                + props.getMaxBodyBytes(), attempt, status);
                    }
                    log.info("HTTP {} {}（{} ms，{} 字节）", status, url, elapsedMs, body.length);
                    return new FetchResult(url, response.uri().toString(), status, body,
                            contentType, attempt, elapsedMs);
                }

                String reason = "HTTP " + status + "，响应片段：" + preview(body);
                if (status >= 500 || status == 429) {
                    lastError = new FetchException(reason, attempt, status);
                    log.warn("可重试失败：{}", reason);
                } else {
                    throw new FetchException(reason, attempt, status);   // 4xx 不重试
                }
            } catch (IOException | InterruptedException ex) {
                lastError = new FetchException(ex.getClass().getSimpleName() + ": " + ex.getMessage(), attempt, null);
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                    throw lastError;
                }
                log.warn("请求异常：{}", lastError.getMessage());
            }

            if (attempt < attempts) {
                sleepQuietly(props.getBackoffMs() * attempt, attempt);
            }
        }
        throw lastError == null ? new FetchException("请求失败：" + url, attempts, null) : lastError;
    }

    /** 保证与上一次真实请求至少间隔 minIntervalMs。 */
    private void awaitTurn(int completedAttempts) {
        long intervalNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(0, props.getMinIntervalMs()));
        long waitNanos;
        synchronized (this) {
            long now = System.nanoTime();
            long earliest = lastRequestNanos + intervalNanos;
            if (now < earliest) {
                waitNanos = earliest - now;
                lastRequestNanos = earliest;
            } else {
                waitNanos = 0L;
                lastRequestNanos = now;
            }
        }
        if (waitNanos > 0) {
            try {
                TimeUnit.NANOSECONDS.sleep(waitNanos);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new FetchException("等待限速间隔时被中断", completedAttempts, null);
            }
        }
    }

    private void sleepQuietly(long millis, int completedAttempts) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new FetchException("重试退避时被中断", completedAttempts, null);
        }
    }

    private String preview(byte[] body) {
        if (body.length == 0) {
            return "(空响应)";
        }
        int length = Math.min(body.length, 300);
        String text = new String(body, 0, length, StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ");
        return text.length() > 200 ? text.substring(0, 200) + "…" : text;
    }

    public record FetchResult(String requestedUrl, String finalUrl, int status, byte[] body,
                              String contentType, int attempts, long durationMs) {
    }

    public static class FetchException extends RuntimeException {
        private final int attempts;
        private final Integer status;

        FetchException(String message, int attempts, Integer status) {
            super(message);
            this.attempts = attempts;
            this.status = status;
        }

        public int attempts() { return attempts; }
        public Integer status() { return status; }
    }
}
