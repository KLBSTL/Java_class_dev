package com.example.hkoweather.dto;

import com.example.hkoweather.domain.CollectLog;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "采集批次日志（持久化）")
public record CollectLogResponse(
        @Schema(description = "日志主键", example = "2") Long id,
        @Schema(description = "批次号", example = "20260315-153012-a1b2") String batchNo,
        @Schema(description = "触发方式", example = "MANUAL") String triggerType,
        @Schema(description = "RUNNING/SUCCESS/PARTIAL/FAILED", example = "SUCCESS") String status,
        @Schema(description = "开始时间") LocalDateTime startedAt,
        @Schema(description = "结束时间；RUNNING 时为 null") LocalDateTime finishedAt,
        @Schema(description = "耗时毫秒") Integer durationMs,
        @Schema(description = "计划文件数", example = "5") Integer totalFiles,
        @Schema(description = "成功文件数", example = "5") Integer successFiles,
        @Schema(description = "五个文件有效行数之和", example = "9135") Integer fetchedRows,
        @Schema(description = "新增记录数", example = "1827") Integer insertedRows,
        @Schema(description = "更新记录数", example = "0") Integer updatedRows,
        @Schema(description = "跳过数 = 未变化 + 文件内重复", example = "0") Integer skippedRows,
        @Schema(description = "失败数 = 日期非法 + 无效行", example = "0") Integer failedRows,
        @Schema(description = "结果摘要或失败原因", example = "合并 1827 天；新增 1827，更新 0，…") String message,
        @Schema(description = "日志行创建时间") LocalDateTime createdAt
) {

    public static CollectLogResponse from(CollectLog log) {
        return new CollectLogResponse(log.getId(), log.getBatchNo(), log.getTriggerType(),
                log.getStatus(), log.getStartedAt(), log.getFinishedAt(), log.getDurationMs(),
                log.getTotalFiles(), log.getSuccessFiles(), log.getFetchedRows(),
                log.getInsertedRows(), log.getUpdatedRows(), log.getSkippedRows(),
                log.getFailedRows(), log.getMessage(), log.getCreatedAt());
    }
}
