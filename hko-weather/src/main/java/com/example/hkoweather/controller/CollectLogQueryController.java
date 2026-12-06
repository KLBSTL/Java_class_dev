package com.example.hkoweather.controller;

import com.example.hkoweather.common.ApiResponse;
import com.example.hkoweather.common.PageResult;
import com.example.hkoweather.dto.CollectLogResponse;
import com.example.hkoweather.service.CollectLogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

@Tag(name = "采集日志查询", description = "只读接口：持久化批次日志分页、单批次详情")
@Validated
@RestController
@RequestMapping("/api/collect/logs")
public class CollectLogQueryController {

    private static final String STATUS_REGEX = "(?i)\\s*(RUNNING|SUCCESS|PARTIAL|FAILED)?\\s*";
    private static final String BATCH_NO_REGEX = "^[A-Za-z0-9-]{1,32}$";

    private final CollectLogQueryService collectLogQueryService;

    public CollectLogQueryController(CollectLogQueryService collectLogQueryService) {
        this.collectLogQueryService = collectLogQueryService;
    }

    @Operation(
            summary = "采集日志分页",
            description = "按 started_at 倒序；status 可空，取值 RUNNING/SUCCESS/PARTIAL/FAILED；page 从 1 开始")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
                    description = "查询成功，data 为 {list,total,page,size}"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "参数校验失败，如 status 非法、page<1、size>50",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping
    public ApiResponse<PageResult<CollectLogResponse>> search(
            @Parameter(description = "状态过滤，可空；RUNNING/SUCCESS/PARTIAL/FAILED", example = "SUCCESS")
            @RequestParam(required = false)
            @Pattern(regexp = STATUS_REGEX,
                    message = "status 仅支持 RUNNING/SUCCESS/PARTIAL/FAILED") String status,

            @Parameter(description = "页码，从 1 开始", example = "1")
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 最小为 1") int page,

            @Parameter(description = "每页条数，1~50", example = "10")
            @RequestParam(defaultValue = "10")
            @Min(value = 1, message = "size 最小为 1")
            @Max(value = 50, message = "size 最大为 50") int size) {

        return ApiResponse.ok(collectLogQueryService.search(normalizeStatus(status), page, size));
    }

    @Operation(summary = "单批次日志详情",
            description = "按 batch_no 查询；返回计数项、耗时与错误摘要，用于解释“新增/更新/跳过/失败”的来源")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
                    description = "查询成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "batchNo 格式非法", content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "批次不存在", content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/{batchNo}")
    public ApiResponse<CollectLogResponse> detail(
            @Parameter(description = "批次号，如 20260315-153012-a1b2", example = "20260315-153012-a1b2",
                    required = true)
            @PathVariable
            @Pattern(regexp = BATCH_NO_REGEX, message = "batchNo 只能包含字母、数字与短横线，长度 1~32")
            String batchNo) {

        return ApiResponse.ok(collectLogQueryService.detail(batchNo));
    }

    /** 空状态按“不筛选”处理；大小写归一后再交给 Service。 */
    private String normalizeStatus(String status) {
        if (status == null) {
            return null;
        }
        String trimmed = status.trim();
        return trimmed.isEmpty() ? null : trimmed.toUpperCase(Locale.ROOT);
    }
}
