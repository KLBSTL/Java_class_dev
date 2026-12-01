package com.example.hkoweather.controller;

import com.example.hkoweather.common.ApiResponse;
import com.example.hkoweather.config.CollectProperties;
import com.example.hkoweather.dto.CollectBatchResponse;
import com.example.hkoweather.dto.CollectStartResponse;
import com.example.hkoweather.service.CollectService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "采集", description = "手动采集香港天文台五项逐日数据（本轮只下载与解析，不入库）")
@Validated
@RestController
@RequestMapping("/api/collect")
public class CollectController {

    private final CollectService collectService;
    private final CollectProperties collectProperties;

    public CollectController(CollectService collectService, CollectProperties collectProperties) {
        this.collectService = collectService;
        this.collectProperties = collectProperties;
    }

    @Operation(summary = "手动启动一次采集",
            description = "异步执行并立即返回批次号；已有批次运行时返回 409")
    @PostMapping("/run")
    public ResponseEntity<ApiResponse<CollectStartResponse>> run() {
        CollectStartResponse started = collectService.start();
        return ResponseEntity.accepted().body(ApiResponse.ok("采集已启动", started));
    }

    @Operation(summary = "最近批次列表（按开始时间倒序）")
    @GetMapping("/batches")
    public ApiResponse<List<CollectBatchResponse>> batches(
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
        return ApiResponse.ok(collectService.recentBatches(limit));
    }

    @Operation(summary = "批次进度与失败原因", description = "含每个文件的阶段、策略、HTTP 状态、行数与 error")
    @GetMapping("/batches/{batchNo}")
    public ApiResponse<CollectBatchResponse> batch(@PathVariable String batchNo) {
        return ApiResponse.ok(collectService.batch(batchNo));
    }

    @Operation(summary = "当前采集配置（数据源、限速、年份范围）")
    @GetMapping("/sources")
    public ApiResponse<SourcesResponse> sources() {
        List<SourceView> views = collectService.sources().stream()
                .map(source -> new SourceView(source.getCode(), source.getLabel(),
                        source.getCatalogUrl(), source.getFallbackUrl()))
                .toList();
        return ApiResponse.ok(new SourcesResponse(collectProperties.getMinIntervalMs(),
                collectProperties.getStartYear(), collectProperties.getEndYear(), views));
    }

    public record SourceView(String code, String label, String catalogUrl, String fallbackUrl) {
    }

    public record SourcesResponse(int minIntervalMs, int startYear, int endYear,
                                  List<SourceView> sources) {
    }
}
