package com.example.hkoweather.service;

import com.example.hkoweather.dto.DbHealthResponse;
import com.example.hkoweather.mapper.HealthMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneId;

@Service
public class HealthService {

    private static final Logger log = LoggerFactory.getLogger(HealthService.class);
    private static final ZoneId HONG_KONG = ZoneId.of("Asia/Hong_Kong");

    private final HealthMapper healthMapper;

    public HealthService(HealthMapper healthMapper) {
        this.healthMapper = healthMapper;
    }

    /**
     * 执行 SELECT 1 并统计三张表行数；失败时返回 DOWN 而不是抛异常，
     * 便于页面/命令行直接看到真实原因。
     */
    public DbHealthResponse checkDatabase() {
        OffsetDateTime checkedAt = OffsetDateTime.now(HONG_KONG);
        try {
            Integer ping = healthMapper.ping();
            String version = healthMapper.databaseVersion();
            long weatherDaily = healthMapper.countWeatherDaily();
            long collectLog = healthMapper.countCollectLog();
            long favorite = healthMapper.countFavorite();

            String message = (ping != null && ping == 1)
                    ? "连接正常，三张表可访问"
                    : "连接正常，但 SELECT 1 返回值异常：" + ping;
            return new DbHealthResponse("UP", "MySQL", version,
                    weatherDaily, collectLog, favorite, message, checkedAt);
        } catch (RuntimeException ex) {
            log.error("数据库连通性检查失败", ex);
            return new DbHealthResponse("DOWN", "MySQL", null,
                    null, null, null, rootMessage(ex), checkedAt);
        }
    }

    private String rootMessage(Throwable ex) {
        Throwable cause = ex;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String text = cause.getClass().getSimpleName() + ": " + cause.getMessage();
        return text.length() > 400 ? text.substring(0, 400) + "…" : text;
    }
}
