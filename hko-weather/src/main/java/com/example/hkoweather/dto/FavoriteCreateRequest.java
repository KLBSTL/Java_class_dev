package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record FavoriteCreateRequest(
        @Schema(description = "天气记录主键", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "recordId 不能为空")
        @Positive(message = "recordId 必须为正整数") Long recordId,

        @Schema(description = "备注，可空，最长 255 字符", example = "台风前一日，注意对比")
        @Size(max = 255, message = "note 最长 255 个字符") String note
) {
}
