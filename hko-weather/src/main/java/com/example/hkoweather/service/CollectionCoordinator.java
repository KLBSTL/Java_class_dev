package com.example.hkoweather.service;

import com.example.hkoweather.mapper.CollectLogMapper;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** MySQL releases a session lock when its owner disconnects, including on process exit. */
@Component
public class CollectionCoordinator {
    private static final Logger log = LoggerFactory.getLogger(CollectionCoordinator.class);
    private final DataSource dataSource;
    private final CollectLogMapper logs;

    CollectionCoordinator(DataSource dataSource, CollectLogMapper logs) {
        this.dataSource = dataSource;
        this.logs = logs;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        try {
            whileIdle(() -> {});
        } catch (RuntimeException ex) {
            log.warn("未能检查遗留批次，将在下次采集前重试", ex);
        }
    }

    boolean whileIdle(Runnable work) {
        // A dedicated connection holds the lock across downloads and short business transactions.
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            try (var rows = statement.executeQuery("SELECT GET_LOCK(CONCAT(DATABASE(), '.collect'), 0)")) {
                if (!rows.next() || rows.getInt(1) != 1) return false;
            }
            try {
                int count = logs.finishInterrupted();
                if (count > 0) log.warn("已结束 {} 个中断的采集批次", count);
                work.run();
            } finally {
                try (var released = statement.executeQuery("SELECT RELEASE_LOCK(CONCAT(DATABASE(), '.collect'))")) {
                    if (!released.next() || released.getInt(1) != 1) throw new SQLException("采集锁已丢失");
                } catch (SQLException ex) {
                    connection.abort(Runnable::run);
                    throw ex;
                }
            }
            return true;
        } catch (SQLException ex) {
            throw new IllegalStateException("无法取得或释放数据库采集锁", ex);
        }
    }
}
