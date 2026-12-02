package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Schema(description = "单日天气详情")
public record WeatherRecordDetailResponse(
        @Schema(description = "记录主键", example = "1") Long id,
        @Schema(description = "站点代码", example = "HKO") String stationCode,
        @Schema(description = "站点名称", example = "香港天文台总部") String stationName,
        @Schema(description = "观测日期", example = "2020-01-01") LocalDate obsDate,
        @Schema(description = "日最高气温 ℃", example = "18.2") BigDecimal maxtC,
        @Schema(description = "日平均气温 ℃", example = "16.9") BigDecimal tempC,
        @Schema(description = "日最低气温 ℃", example = "15.1") BigDecimal mintC,
        @Schema(description = "日平均相对湿度 %", example = "72.0") BigDecimal rhPct,
        @Schema(description = "日平均气压 hPa", example = "1019.30") BigDecimal mslpHpa,
        @Schema(description = "缺失变量，分号分隔", example = "mslp") String missingFields,
        @Schema(description = "来源数据集目录页") String sourceUrl,
        @Schema(description = "产出该行的采集批次（collect_log.id）", example = "1") Long collectLogId,
        @Schema(description = "首次入库时间") LocalDateTime createdAt,
        @Schema(description = "最后更新时间") LocalDateTime updatedAt,
        @Schema(description = "是否已收藏") boolean favorited,
        @Schema(description = "最后写入该记录的采集批次号") String batchNo,
        @Schema(description = "该采集批次的完成时间") LocalDateTime finishedAt
) {
}
