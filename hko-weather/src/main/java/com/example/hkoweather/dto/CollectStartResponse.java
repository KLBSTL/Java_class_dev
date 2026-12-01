package com.example.hkoweather.dto;

import java.time.Instant;

public record CollectStartResponse(String batchNo, String status, int totalFiles,
                                   Instant startedAt, String pollUrl) {
}
