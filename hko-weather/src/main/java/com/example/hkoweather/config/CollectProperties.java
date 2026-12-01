package com.example.hkoweather.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "hko.collect")
public class CollectProperties {

    private int minIntervalMs = 1000;
    private int connectTimeoutMs = 10_000;
    private int requestTimeoutMs = 30_000;
    private int maxAttempts = 3;
    private long backoffMs = 1_000;
    private int maxBodyBytes = 5 * 1024 * 1024;
    private int maxBatchesRetained = 20;
    private String cacheDir = "collect/cache";
    private boolean cacheEnabled = true;
    private int startYear = 2020;
    private int endYear = 2024;
    private String sourcePageUrl = "https://data.weather.gov.hk/weatherAPI/hko_data/csdi/dataset/";
    private int importChunkSize = 500;
    private List<String> allowedHosts = new ArrayList<>();
    private List<Source> sources = new ArrayList<>();

    public Source findSource(String code) {
        return sources.stream()
                .filter(source -> source.getCode() != null && source.getCode().equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("未配置采集数据源：" + code));
    }

    public int getMinIntervalMs() { return minIntervalMs; }
    public void setMinIntervalMs(int minIntervalMs) { this.minIntervalMs = minIntervalMs; }

    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }

    public int getRequestTimeoutMs() { return requestTimeoutMs; }
    public void setRequestTimeoutMs(int requestTimeoutMs) { this.requestTimeoutMs = requestTimeoutMs; }

    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }

    public long getBackoffMs() { return backoffMs; }
    public void setBackoffMs(long backoffMs) { this.backoffMs = backoffMs; }

    public int getMaxBodyBytes() { return maxBodyBytes; }
    public void setMaxBodyBytes(int maxBodyBytes) { this.maxBodyBytes = maxBodyBytes; }

    public int getMaxBatchesRetained() { return maxBatchesRetained; }
    public void setMaxBatchesRetained(int maxBatchesRetained) { this.maxBatchesRetained = maxBatchesRetained; }

    public String getCacheDir() { return cacheDir; }
    public void setCacheDir(String cacheDir) { this.cacheDir = cacheDir; }

    public boolean isCacheEnabled() { return cacheEnabled; }
    public void setCacheEnabled(boolean cacheEnabled) { this.cacheEnabled = cacheEnabled; }

    public int getStartYear() { return startYear; }
    public void setStartYear(int startYear) { this.startYear = startYear; }

    public int getEndYear() { return endYear; }
    public void setEndYear(int endYear) { this.endYear = endYear; }

    public String getSourcePageUrl() { return sourcePageUrl; }
    public void setSourcePageUrl(String sourcePageUrl) { this.sourcePageUrl = sourcePageUrl; }

    public int getImportChunkSize() { return importChunkSize; }
    public void setImportChunkSize(int importChunkSize) { this.importChunkSize = importChunkSize; }

    public List<String> getAllowedHosts() { return allowedHosts; }
    public void setAllowedHosts(List<String> allowedHosts) { this.allowedHosts = allowedHosts; }

    public List<Source> getSources() { return sources; }
    public void setSources(List<Source> sources) { this.sources = sources; }

    /** 一个观测变量对应一个官方文件，及其所属目录页。 */
    public static class Source {

        private String code;
        private String label;
        private String catalogUrl;
        private String fallbackUrl;

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }

        public String getLabel() { return label; }
        public void setLabel(String label) { this.label = label; }

        public String getCatalogUrl() { return catalogUrl; }
        public void setCatalogUrl(String catalogUrl) { this.catalogUrl = catalogUrl; }

        public String getFallbackUrl() { return fallbackUrl; }
        public void setFallbackUrl(String fallbackUrl) { this.fallbackUrl = fallbackUrl; }
    }
}
