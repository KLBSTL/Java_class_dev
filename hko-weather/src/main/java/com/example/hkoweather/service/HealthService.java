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

    public DbHealthResponse checkDatabase() {
        OffsetDateTime checkedAt = OffsetDateTime.now(HONG_KONG);
        try {
            Integer ping = healthMapper.ping();
            if (!Integer.valueOf(1).equals(ping)) {
                throw new IllegalStateException("健康检查探针返回异常");
            }
            String version = healthMapper.databaseVersion();
            long weatherDaily = healthMapper.countWeatherDaily();
            long collectLog = healthMapper.countCollectLog();
            long favorite = healthMapper.countFavorite();

            return new DbHealthResponse("UP", "MySQL", version,
                    weatherDaily, collectLog, favorite, "连接正常，三张表可访问", checkedAt);
        } catch (RuntimeException ex) {
            log.error("数据库连通性检查失败", ex);
            return new DbHealthResponse("DOWN", "MySQL", null,
                    null, null, null, "数据库暂不可用（DB_HEALTH_DOWN）", checkedAt);
        }
    }

}
