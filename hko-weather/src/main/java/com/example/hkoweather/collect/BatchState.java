package com.example.hkoweather.collect;

import com.example.hkoweather.config.CollectProperties;
import com.example.hkoweather.dto.CollectBatchResponse;
import com.example.hkoweather.dto.CollectFileResponse;
import com.example.hkoweather.dto.ImportResult;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 进行中与最近批次的实时状态，最终计数另存到 collect_log。 */
public class BatchState {

    private static final int MAX_MESSAGES = 200;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final ZoneId HONG_KONG = ZoneId.of("Asia/Hong_Kong");

    private final String batchNo;
    private final Instant startedAt = Instant.now();
    private final List<FileTaskState> files = new ArrayList<>();
    private final List<String> messages = Collections.synchronizedList(new ArrayList<>());

    private Instant finishedAt;
    private String status = "RUNNING";
    private String currentStep = "排队中";
    private String failureReason;
    private Long collectLogId;
    private volatile ImportResult importResult;
    private boolean importFailed;
    private String importFailure;

    public BatchState(String batchNo, List<CollectProperties.Source> sources) {
        this.batchNo = batchNo;
        for (CollectProperties.Source source : sources) {
            files.add(new FileTaskState(source.getCode(), source.getLabel()));
        }
    }

    public synchronized void addMessage(String text) {
        messages.add(TIME_FORMAT.format(LocalTime.now(HONG_KONG)) + " " + text);
        while (messages.size() > MAX_MESSAGES) {
            messages.remove(0);
        }
    }

    public synchronized void setCurrentStep(String step) {
        this.currentStep = step;
    }

    public synchronized void finish() {
        this.finishedAt = Instant.now();
        int succeeded = 0;
        int failed = 0;
        List<String> reasons = new ArrayList<>();
        for (FileTaskState file : files) {
            if ("DONE".equals(file.getPhase())) {
                succeeded++;
            } else if ("FAILED".equals(file.getPhase())) {
                failed++;
                reasons.add(file.getCode() + "：" + file.getError());
            } else {
                failed++;
                reasons.add(file.getCode() + "：未执行完成（" + file.getPhase() + "）");
            }
        }
        if (failed == 0) {
            status = "SUCCESS";
        } else if (succeeded == 0) {
            status = "FAILED";
        } else {
            status = "PARTIAL";
        }
        currentStep = "已结束";
        failureReason = failed == 0 ? null : String.join("；", reasons);
        if (importFailed) {
            status = "FAILED";
            String prefix = failureReason == null ? "" : failureReason + "；";
            failureReason = prefix + "入库失败：" + importFailure;
        }
        addMessage("批次结束：" + status + "，成功 " + succeeded + "/" + files.size() + " 个文件");
    }

    public synchronized CollectBatchResponse toResponse() {
        List<CollectFileResponse> fileViews = new ArrayList<>();
        int completed = 0, succeeded = 0, failed = 0;
        long totalRows = 0L;
        for (FileTaskState file : files) {
            fileViews.add(file.toResponse());
            if ("DONE".equals(file.getPhase())) {
                completed++;
                succeeded++;
            } else if ("FAILED".equals(file.getPhase())) {
                completed++;
                failed++;
            }
            if (file.getRowsParsed() != null) {
                totalRows += file.getRowsParsed();
            }
        }
        int total = files.size();
        int progress = total == 0 ? 100 : (int) Math.round(completed * 100.0 / total);
        Long durationMs = finishedAt == null
                ? null
                : Duration.between(startedAt, finishedAt).toMillis();

        List<String> messageView;
        synchronized (messages) {
            messageView = List.copyOf(messages);
        }
        return new CollectBatchResponse(batchNo, collectLogId, status, currentStep, startedAt,
                finishedAt, durationMs, total, completed, succeeded, failed, progress, totalRows,
                failureReason, importResult, fileViews, messageView);
    }

    public String getBatchNo() { return batchNo; }
    public Instant getStartedAt() { return startedAt; }
    public synchronized Instant getFinishedAt() { return finishedAt; }
    public synchronized String getStatus() { return status; }
    public List<FileTaskState> getFiles() { return files; }

    public Long getCollectLogId() { return collectLogId; }

    public synchronized void setCollectLogId(Long collectLogId) { this.collectLogId = collectLogId; }

    public ImportResult getImportResult() { return importResult; }

    public synchronized void setImportResult(ImportResult importResult) { this.importResult = importResult; }

    public synchronized void markImportFailed(String reason) {
        this.importFailed = true;
        this.importFailure = reason;
    }

    public synchronized String getFailureReason() { return failureReason; }
}
