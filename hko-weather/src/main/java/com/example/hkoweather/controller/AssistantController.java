package com.example.hkoweather.controller;

import com.example.hkoweather.common.ApiResponse;
import com.example.hkoweather.service.WeatherAssistant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {
    public record Question(@NotBlank @Size(max = 300) String question) {}
    private final WeatherAssistant assistant;
    public AssistantController(WeatherAssistant assistant) { this.assistant = assistant; }

    @PostMapping("/ask")
    @Operation(summary = "询问香港总站历史天气或系统用法，返回数据依据和可打开的观测日期")
    public ApiResponse<WeatherAssistant.Answer> ask(@Valid @RequestBody Question question) {
        return ApiResponse.ok(assistant.ask(question.question().strip()));
    }
}
