package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

@Schema(description = "数据库连通性检查结果")
public record DbHealthResponse(
        @Schema(description = "UP / DOWN") String status,
        @Schema(description = "数据库产品") String database,
        @Schema(description = "数据库版本") String version,
        @Schema(description = "weather_daily 行数") Long weatherDailyCount,
        @Schema(description = "collect_log 行数") Long collectLogCount,
        @Schema(description = "favorite 行数") Long favoriteCount,
        @Schema(description = "说明或失败原因摘要") String message,
        @Schema(description = "检查时间（香港时区）") OffsetDateTime checkedAt
) {
}
