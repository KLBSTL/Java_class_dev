package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

@Schema(description = "单个官方文件的采集状态")
public record CollectFileResponse(
        String code,
        String label,
        @Schema(description = "PENDING/RESOLVING/DOWNLOADING/PARSING/DONE/FAILED") String phase,
        @Schema(description = "PAGE_MATCH 或 FALLBACK") String resolveStrategy,
        String resolvedUrl,
        String finalUrl,
        @Schema(description = "落盘缓存相对路径，未缓存为 null") String cachedFile,
        Integer httpStatus,
        long bytes,
        int attempts,
        Long downloadMs,
        Long parseMs,
        @Schema(description = "年份范围内有效行数") Integer rowsParsed,
        Integer numericValues,
        Integer missingValues,
        LocalDate dateFrom,
        LocalDate dateTo,
        @Schema(description = "失败原因摘要") String error
) {
}
