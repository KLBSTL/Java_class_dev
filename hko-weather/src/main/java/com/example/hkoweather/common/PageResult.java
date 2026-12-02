package com.example.hkoweather.common;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "通用分页结果")
public record PageResult<T>(
        @Schema(description = "当前页数据") List<T> list,
        @Schema(description = "总条数", example = "1827") long total,
        @Schema(description = "当前页码，从 1 开始", example = "1") int page,
        @Schema(description = "每页条数", example = "10") int size,
        @Schema(description = "总页数", example = "183") int pages
) {

    public static <T> PageResult<T> of(List<T> list, long total, int page, int size) {
        int pages = size <= 0 ? 0 : (int) ((total + size - 1) / size);
        return new PageResult<>(list, total, page, size, pages);
    }
}
