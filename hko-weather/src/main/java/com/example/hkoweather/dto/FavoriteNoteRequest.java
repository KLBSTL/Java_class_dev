package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

public record FavoriteNoteRequest(
        @Schema(description = "备注；传空字符串表示清除备注，最长 255 字符", example = "已复核")
        @Size(max = 255, message = "note 最长 255 个字符") String note
) {
}
