package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "一次采集批次的进度与结果")
public record CollectBatchResponse(
        String batchNo,
        @Schema(description = "collect_log 主键，为空表示日志未写入") Long collectLogId,
        @Schema(description = "RUNNING/SUCCESS/PARTIAL/FAILED") String status,
        String currentStep,
        Instant startedAt,
        Instant finishedAt,
        Long durationMs,
        int totalFiles,
        int completedFiles,
        int succeededFiles,
        int failedFiles,
        @Schema(description = "已完成文件百分比") int progressPercent,
        @Schema(description = "五个文件有效行数之和，不等于入库记录数") long totalRowsParsed,
        String failureReason,
        @Schema(description = "合并与入库结果，未入库时为 null") ImportResult importResult,
        List<CollectFileResponse> files,
        List<String> messages
) {
}
