package com.example.hkoweather.controller;

import com.example.hkoweather.common.ApiResponse;
import com.example.hkoweather.common.PageResult;
import com.example.hkoweather.dto.WeatherRecordDetailResponse;
import com.example.hkoweather.dto.WeatherRecordResponse;
import com.example.hkoweather.service.WeatherQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "天气查询", description = "只读接口：关键词搜索分页、单日详情")
@Validated
@RestController
@RequestMapping("/api/weather")
public class WeatherController {

    /** 排序白名单，避免把前端字符串直接拼进 SQL */
    private static final String SORT_REGEX = "date_desc|date_asc";

    private final WeatherQueryService weatherQueryService;

    public WeatherController(WeatherQueryService weatherQueryService) {
        this.weatherQueryService = weatherQueryService;
    }

    @Operation(
            summary = "天气记录分页 + 关键词搜索",
            description = "page 从 1 开始，size 上限 50；keyword 可空，匹配日期（yyyy、yyyy-MM 或 yyyy-MM-dd）或站点名；"
                    + "sort 仅允许 date_desc（默认）/ date_asc")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
                    description = "查询成功，data 为 {list,total,page,size}"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "参数校验失败，如 page<1、size>50、sort 不在白名单",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/records")
    public ApiResponse<PageResult<WeatherRecordResponse>> search(
            @Parameter(description = "页码，从 1 开始", example = "1")
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 最小为 1") int page,

            @Parameter(description = "每页条数，1~50", example = "10")
            @RequestParam(defaultValue = "10")
            @Min(value = 1, message = "size 最小为 1")
            @Max(value = 50, message = "size 最大为 50") int size,

            @Parameter(description = "关键词，可空；匹配日期或站点名，最长 32 字符", example = "2020-01")
            @RequestParam(required = false)
            @Size(max = 32, message = "keyword 最长 32 个字符") String keyword,

            @Parameter(description = "排序：date_desc（默认）/ date_asc", example = "date_desc")
            @RequestParam(defaultValue = "date_desc")
            @Pattern(regexp = SORT_REGEX, message = "sort 仅支持 date_desc 或 date_asc") String sort) {

        return ApiResponse.ok(weatherQueryService.search(page, size, normalizeKeyword(keyword), sort));
    }

    @Operation(summary = "单日天气详情",
            description = "按 weather_daily 主键查询；返回五项观测、缺失字段提示、来源页与采集批次")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
                    description = "查询成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "id 非法（非正整数）", content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "记录不存在", content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/records/{id}")
    public ApiResponse<WeatherRecordDetailResponse> detail(
            @Parameter(description = "天气记录主键", example = "1", required = true)
            @PathVariable @Positive(message = "id 必须为正整数") long id) {

        return ApiResponse.ok(weatherQueryService.detail(id));
    }

    /** 空白关键词按“不筛选”处理，避免 LIKE '%%' 全表扫描式查询。 */
    private String normalizeKeyword(String keyword) {
        if (keyword == null) {
            return null;
        }
        String trimmed = keyword.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
