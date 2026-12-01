package com.example.hkoweather.collect;

import com.example.hkoweather.dto.CollectFileResponse;

import java.time.LocalDate;

/** 单个文件的采集状态（内存）。 */
public class FileTaskState {

    private final String code;
    private final String label;

    private volatile String phase = "PENDING";
    private volatile String resolveStrategy;
    private volatile String resolvedUrl;
    private volatile String finalUrl;
    private volatile String cachedFile;
    private volatile Integer httpStatus;
    private volatile long bytes;
    private volatile int attempts;
    private volatile Long downloadMs;
    private volatile Long parseMs;
    private volatile Integer badDateRows;
    private volatile Integer duplicateDates;
    private volatile Integer rowsParsed;
    private volatile Integer numericValues;
    private volatile Integer missingValues;
    private volatile LocalDate dateFrom;
    private volatile LocalDate dateTo;
    private volatile String error;

    public FileTaskState(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public void applyParse(CsvDailyParser.ParseSummary summary, long elapsedMs) {
        this.parseMs = elapsedMs;
        this.rowsParsed = summary.rowsInRange();
        this.numericValues = summary.numericValues();
        this.missingValues = summary.missingValues();
        this.badDateRows = summary.badDateRows();
        this.duplicateDates = summary.duplicateDates();
        this.dateFrom = summary.minDate();
        this.dateTo = summary.maxDate();
    }

    public CollectFileResponse toResponse() {
        return new CollectFileResponse(code, label, phase, resolveStrategy, resolvedUrl, finalUrl,
                cachedFile, httpStatus, bytes, attempts, downloadMs, parseMs, rowsParsed,
                numericValues, missingValues, dateFrom, dateTo, error);
    }

    public Integer getBadDateRows() { return badDateRows; }
    public Integer getDuplicateDates() { return duplicateDates; }

    public String getCode() { return code; }
    public String getLabel() { return label; }
    public String getPhase() { return phase; }
    public void setPhase(String phase) { this.phase = phase; }
    public String getResolveStrategy() { return resolveStrategy; }
    public void setResolveStrategy(String resolveStrategy) { this.resolveStrategy = resolveStrategy; }
    public String getResolvedUrl() { return resolvedUrl; }
    public void setResolvedUrl(String resolvedUrl) { this.resolvedUrl = resolvedUrl; }
    public String getFinalUrl() { return finalUrl; }
    public void setFinalUrl(String finalUrl) { this.finalUrl = finalUrl; }
    public String getCachedFile() { return cachedFile; }
    public void setCachedFile(String cachedFile) { this.cachedFile = cachedFile; }
    public Integer getHttpStatus() { return httpStatus; }
    public void setHttpStatus(Integer httpStatus) { this.httpStatus = httpStatus; }
    public long getBytes() { return bytes; }
    public void setBytes(long bytes) { this.bytes = bytes; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public Long getDownloadMs() { return downloadMs; }
    public void setDownloadMs(Long downloadMs) { this.downloadMs = downloadMs; }
    public Long getParseMs() { return parseMs; }
    public Integer getRowsParsed() { return rowsParsed; }
    public LocalDate getDateFrom() { return dateFrom; }
    public LocalDate getDateTo() { return dateTo; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
}
