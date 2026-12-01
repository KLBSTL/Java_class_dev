package com.example.hkoweather.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "本批次合并与入库结果")
public record ImportResult(
        @Schema(description = "按日期合并后的天数") int mergedDates,
        int inserted,
        int updated,
        @Schema(description = "已存在且值完全一致，未写库") int unchanged,
        @Schema(description = "五项全空的无效行，计入失败") int invalid,
        @Schema(description = "实际提交 upsert 的行数 = inserted + updated") int upsertAttempted,
        int chunks,
        long elapsedMs
) {
}
