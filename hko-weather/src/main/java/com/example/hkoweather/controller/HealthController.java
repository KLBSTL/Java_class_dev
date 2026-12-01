package com.example.hkoweather.controller;

import com.example.hkoweather.common.ApiResponse;
import com.example.hkoweather.dto.DbHealthResponse;
import com.example.hkoweather.service.HealthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.time.ZoneId;

@Tag(name = "健康检查", description = "启动自检：应用存活与数据库连通性")
@RestController
@RequestMapping("/api")
public class HealthController {

    private final HealthService healthService;

    public HealthController(HealthService healthService) {
        this.healthService = healthService;
    }

    @Operation(summary = "应用存活检查（不访问数据库）")
    @GetMapping("/ping")
    public ApiResponse<PingResponse> ping() {
        return ApiResponse.ok(new PingResponse("hko-weather", "UP",
                OffsetDateTime.now(ZoneId.of("Asia/Hong_Kong"))));
    }

    @Operation(summary = "数据库连通性检查", description = "执行 SELECT 1，并统计三张表行数；DOWN 时返回 HTTP 503")
    @GetMapping("/health/db")
    public ResponseEntity<ApiResponse<DbHealthResponse>> databaseHealth() {
        DbHealthResponse data = healthService.checkDatabase();
        if ("UP".equals(data.status())) {
            return ResponseEntity.ok(ApiResponse.ok(data));
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.fail(HttpStatus.SERVICE_UNAVAILABLE.value(), data.message(), data));
    }

    public record PingResponse(String application, String status, OffsetDateTime serverTime) {
    }
}
