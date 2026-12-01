package com.example.hkoweather.collect;

import com.example.hkoweather.config.CollectProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析资料一线通数据集页面中的 CSV 下载链接。
 * 页面为前端渲染，可能不含 CSV 直链；匹配不到时回退固定官方入口，并标注 FALLBACK。
 */
@Component
public class CatalogResolver {

    private static final Logger log = LoggerFactory.getLogger(CatalogResolver.class);

    private static final Pattern CSV_LINK = Pattern.compile(
            "https?://[^\\s\"'<>\\\\]+?\\.csv(?:\\?[^\\s\\\"'<>\\\\]*)?",
            Pattern.CASE_INSENSITIVE);

    private final CollectProperties props;

    public CatalogResolver(CollectProperties props) {
        this.props = props;
    }

    /**
     * @param pageCache 同一批次内按目录页 URL 缓存候选链接，避免重复请求同一页面
     */
    public Resolution resolve(CollectProperties.Source source, HttpFetcher fetcher,
                              Map<String, List<String>> pageCache) {
        String catalogUrl = source.getCatalogUrl();
        List<String> candidates = pageCache.get(catalogUrl);

        if (candidates == null) {
            try {
                String html = decodeBody(fetcher.fetch(catalogUrl));
                candidates = extractCsvLinks(html);
                pageCache.put(catalogUrl, candidates);
                log.info("目录页 {} 提取到 {} 个 CSV 候选链接", catalogUrl, candidates.size());
            } catch (RuntimeException ex) {
                return fallback(source, "资源目录页获取失败（" + rootMessage(ex) + "），改用官方固定入口");
            }
        }

        String matched = matchByCode(candidates, source.getCode());
        if (matched != null) {
            log.info("{} 命中目录页链接：{}", source.getCode(), matched);
            return new Resolution(matched, "PAGE_MATCH", "资源目录页匹配到 " + matched);
        }
        return fallback(source, "资源目录页未发现与 " + source.getCode() + " 对应的 CSV 链接，改用官方固定入口");
    }

    private Resolution fallback(CollectProperties.Source source, String note) {
        String url = source.getFallbackUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalStateException(note + "；且未配置固定入口（fallback-url）");
        }
        log.warn("{} 使用固定官方入口：{}（{}）", source.getCode(), url, note);
        return new Resolution(url, "FALLBACK", note);
    }

    private List<String> extractCsvLinks(String html) {
        String normalized = html
                .replace("\\u002F", "/")
                .replace("\\/", "/")
                .replace("&amp;", "&");
        Set<String> links = new LinkedHashSet<>();
        Matcher matcher = CSV_LINK.matcher(normalized);
        while (matcher.find()) {
            String url = matcher.group();
            if (hostAllowed(url)) {
                links.add(url);
            }
        }
        return new ArrayList<>(links);
    }

    private String matchByCode(List<String> candidates, String code) {
        String upperCode = code.toUpperCase(Locale.ROOT);
        String token = "_" + upperCode + "_";
        for (String candidate : candidates) {
            String fileName = fileNameOf(candidate).toUpperCase(Locale.ROOT);
            if (fileName.contains(token) || fileName.endsWith(upperCode + "_ALL.CSV")) {
                return candidate;
            }
        }
        for (String candidate : candidates) {
            String fileName = fileNameOf(candidate).toUpperCase(Locale.ROOT);
            if (fileName.contains("HKO") && fileName.contains(upperCode)) {
                return candidate;
            }
        }
        return null;
    }

    private boolean hostAllowed(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            String scheme = uri.getScheme();
            if (host == null || scheme == null) {
                return false;
            }
            if (!scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("http")) {
                return false;
            }
            String lowerHost = host.toLowerCase(Locale.ROOT);
            return props.getAllowedHosts().stream()
                    .filter(h -> h != null && !h.isBlank())
                    .map(h -> h.toLowerCase(Locale.ROOT))
                    .anyMatch(h -> lowerHost.equals(h) || lowerHost.endsWith("." + h));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private String fileNameOf(String url) {
        try {
            String path = URI.create(url).getPath();
            if (path == null || path.isBlank()) {
                return "";
            }
            int slash = path.lastIndexOf('/');
            return slash >= 0 ? path.substring(slash + 1) : path;
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    private String decodeBody(HttpFetcher.FetchResult result) {
        String charset = StandardCharsets.UTF_8.name();
        String contentType = result.contentType() == null ? "" : result.contentType().toLowerCase(Locale.ROOT);
        int charsetIndex = contentType.indexOf("charset=");
        if (charsetIndex >= 0) {
            String candidate = contentType.substring(charsetIndex + 8).replace("\"", "").trim();
            int semicolon = candidate.indexOf(';');
            charset = semicolon >= 0 ? candidate.substring(0, semicolon) : candidate;
        }
        String text;
        try {
            text = new String(result.body(), charset);
        } catch (Exception ex) {
            text = new String(result.body(), StandardCharsets.UTF_8);
        }
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        return text;
    }

    private String rootMessage(Throwable ex) {
        Throwable cause = ex;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String text = cause.getClass().getSimpleName() + ": " + cause.getMessage();
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }

    /** strategy: PAGE_MATCH（目录页命中）/ FALLBACK（固定入口回退） */
    public record Resolution(String url, String strategy, String note) {
    }
}
