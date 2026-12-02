package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "天气记录（列表项）")
public record WeatherRecordResponse(
        @Schema(description = "记录主键", example = "1") Long id,
        @Schema(description = "站点代码", example = "HKO") String stationCode,
        @Schema(description = "站点名称", example = "香港天文台总部") String stationName,
        @Schema(description = "观测日期", example = "2020-01-01") LocalDate obsDate,
        @Schema(description = "日最高气温 ℃；null 表示缺测", example = "18.2") BigDecimal maxtC,
        @Schema(description = "日平均气温 ℃", example = "16.9") BigDecimal tempC,
        @Schema(description = "日最低气温 ℃", example = "15.1") BigDecimal mintC,
        @Schema(description = "日平均相对湿度 %", example = "72.0") BigDecimal rhPct,
        @Schema(description = "日平均气压 hPa", example = "1019.30") BigDecimal mslpHpa,
        @Schema(description = "缺失变量，分号分隔；null 表示五项齐全", example = "mslp") String missingFields,
        @Schema(description = "是否已收藏") boolean favorited
) {
}
