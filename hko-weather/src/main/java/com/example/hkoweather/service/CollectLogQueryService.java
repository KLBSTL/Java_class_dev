package com.example.hkoweather.service;

import com.example.hkoweather.common.ApiException;
import com.example.hkoweather.common.PageResult;
import com.example.hkoweather.domain.CollectLog;
import com.example.hkoweather.dto.CollectLogResponse;
import com.example.hkoweather.mapper.CollectLogMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class CollectLogQueryService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final Set<String> STATUSES = Set.of("RUNNING", "SUCCESS", "PARTIAL", "FAILED");

    private final CollectLogMapper collectLogMapper;

    public CollectLogQueryService(CollectLogMapper collectLogMapper) {
        this.collectLogMapper = collectLogMapper;
    }

    @Transactional(readOnly = true)
    public PageResult<CollectLogResponse> search(String status, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        String normalized = normalizeStatus(status);

        long total = collectLogMapper.countLogs(normalized);
        List<CollectLogResponse> list = List.of();
        long offset = (long) (safePage - 1) * safeSize;
        if (offset < total) {
            list = collectLogMapper.selectPage(normalized, safeSize, offset).stream()
                    .map(CollectLogResponse::from)
                    .toList();
        }
        return PageResult.of(list, total, safePage, safeSize);
    }

    public CollectLogResponse detail(String batchNo) {
        CollectLog log = collectLogMapper.selectByBatchNo(batchNo);
        if (log == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "采集批次不存在：" + batchNo);
        }
        return CollectLogResponse.from(log);
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "status 仅支持 RUNNING / SUCCESS / PARTIAL / FAILED");
        }
        return normalized;
    }
}
