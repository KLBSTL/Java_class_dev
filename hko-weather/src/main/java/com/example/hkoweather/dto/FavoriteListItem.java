package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Schema(description = "收藏列表项（已联接当日天气）")
public record FavoriteListItem(
        Long id,
        Long recordId,
        String note,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDate obsDate,
        BigDecimal maxtC,
        BigDecimal tempC,
        BigDecimal mintC,
        BigDecimal rhPct,
        BigDecimal mslpHpa,
        String missingFields
) {
}
