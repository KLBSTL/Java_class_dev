package com.example.hkoweather.controller;

import com.example.hkoweather.common.ApiResponse;
import com.example.hkoweather.service.ClimateService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/weather")
public class ClimateController {
    private final ClimateService climate;

    public ClimateController(ClimateService climate) { this.climate = climate; }

    @Operation(summary = "比较总站两个月的平均气温、有效天数与并列最高温日期")
    @GetMapping("/month-comparison")
    public ApiResponse<ClimateService.Comparison> compare(@RequestParam String first, @RequestParam String second) {
        return ApiResponse.ok(climate.compare(first, second));
    }
}
