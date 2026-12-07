package com.example.hkoweather.service;

import com.example.hkoweather.collect.BatchState;
import com.example.hkoweather.collect.CatalogResolver;
import com.example.hkoweather.collect.CsvDailyParser;
import com.example.hkoweather.collect.FileTaskState;
import com.example.hkoweather.collect.HttpFetcher;
import com.example.hkoweather.common.ApiException;
import com.example.hkoweather.config.CollectProperties;
import com.example.hkoweather.dto.CollectBatchResponse;
import com.example.hkoweather.dto.CollectStartResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.hkoweather.domain.CollectLog;
import com.example.hkoweather.dto.ImportResult;
import com.example.hkoweather.mapper.CollectLogMapper;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class CollectService {

    private static final Logger log = LoggerFactory.getLogger(CollectService.class);
    private static final ZoneId HONG_KONG = ZoneId.of("Asia/Hong_Kong");
    private static final DateTimeFormatter BATCH_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(HONG_KONG);

    private final CollectionCoordinator coordinator;
    private final TransactionTemplate transactions;
    private final CollectProperties props;
    private final HttpFetcher fetcher;
    private final CatalogResolver resolver;
    private final CsvDailyParser parser;
    private final ExecutorService collectExecutor;
    private final WeatherImportService importService;
    private final CollectLogMapper collectLogMapper;

    /** 最近批次的实时进度，收尾统计保存在 collect_log。 */
    private final Map<String, BatchState> batches = new ConcurrentHashMap<>();
    /** 当前运行中的批次号；null 表示空闲 */
    private final AtomicReference<String> runningBatch = new AtomicReference<>();

    public CollectService(CollectProperties props, HttpFetcher fetcher, CatalogResolver resolver,
                          CsvDailyParser parser, ExecutorService collectExecutor,
                          WeatherImportService importService, CollectLogMapper collectLogMapper,
                          TransactionTemplate transactions, CollectionCoordinator coordinator) {
        this.coordinator = coordinator;
        this.transactions = transactions;
        this.props = props;
        this.fetcher = fetcher;
        this.resolver = resolver;
        this.parser = parser;
        this.collectExecutor = collectExecutor;
        this.importService = importService;
        this.collectLogMapper = collectLogMapper;
        if (props.getMinIntervalMs() < 1000) {
            log.warn("min-interval-ms={} 低于课程要求，已强制改为 1000ms", props.getMinIntervalMs());
            props.setMinIntervalMs(1000);
        }
    }

    /** 手动启动一次采集；异步执行，立即返回批次号。 */
    public CollectStartResponse start() {
        String batchNo = newBatchNo();
        if (!runningBatch.compareAndSet(null, batchNo)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "已有采集批次正在运行：" + runningBatch.get() + "，请等待其结束");
        }

        BatchState state = new BatchState(batchNo, props.getSources());
        batches.put(batchNo, state);
        try {
            collectExecutor.submit(() -> runExclusively(state));
        } catch (RuntimeException ex) {
            runningBatch.compareAndSet(batchNo, null);
            batches.remove(batchNo);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "采集线程池不可用：" + ex.getMessage());
        }
        prune();
        log.info("批次 {} 已提交，共 {} 个文件，请求间隔 {}ms",
                batchNo, state.getFiles().size(), props.getMinIntervalMs());
        return new CollectStartResponse(batchNo, state.getStatus(), state.getFiles().size(),
                state.getStartedAt(), "/api/collect/batches/" + batchNo);
    }

    /** 最近批次（按开始时间倒序），用于页面/命令行查看进度。 */
    public List<CollectBatchResponse> recentBatches(int limit) {
        return batches.values().stream()
                .sorted(Comparator.comparing(BatchState::getStartedAt).reversed())
                .limit(Math.max(1, limit))
                .map(BatchState::toResponse)
                .toList();
    }

    /** 单个批次的进度与失败原因。 */
    public CollectBatchResponse batch(String batchNo) {
        BatchState state = batches.get(batchNo);
        if (state == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "批次不存在：" + batchNo);
        }
        return state.toResponse();
    }

    /** 当前配置的数据源（供页面展示，不触发网络）。 */
    public List<CollectProperties.Source> sources() {
        return props.getSources();
    }

    // ------------------------------------------------------------------ //
    // 批次执行
    // ------------------------------------------------------------------ //
    private void runExclusively(BatchState batch) {
        try {
            if (!coordinator.whileIdle(() -> runBatch(batch))) {
                throw new IllegalStateException("另一实例正在采集，请稍后重试");
            }
        } catch (RuntimeException ex) {
            log.warn("无法协调采集批次 {}", batch.getBatchNo(), ex);
            synchronized (batch) {
                if (batch.getFinishedAt() == null) {
                    batch.markImportFailed(ex.getMessage());
                    batch.finish();
                }
            }
        } finally {
            runningBatch.compareAndSet(batch.getBatchNo(), null);
        }
    }

    private void runBatch(BatchState batch) {
        LocalDateTime startedAt = LocalDateTime.now(HONG_KONG);
        Map<String, Map<LocalDate, Double>> collected = new HashMap<>();
        try {
            batch.addMessage("开始采集：五个官方文件串行下载，任意两次请求间隔 >= "
                    + props.getMinIntervalMs() + "ms；年份范围 " + props.getStartYear()
                    + "-" + props.getEndYear());

            CollectLog logRow = new CollectLog();
            logRow.setBatchNo(batch.getBatchNo());
            logRow.setStartedAt(startedAt);
            logRow.setTotalFiles(batch.getFiles().size());
            try {
                collectLogMapper.insertRunning(logRow);
                batch.setCollectLogId(logRow.getId());
                batch.addMessage("批次日志已写入 collect_log，id=" + logRow.getId());
            } catch (RuntimeException ex) {
                batch.markImportFailed("创建批次日志失败");
                batch.addMessage("批次日志写入失败，本批次终止（不下载、不入库）：" + rootMessage(ex));
                return;
            }

            Map<String, List<String>> pageCache = new HashMap<>();
            for (FileTaskState file : batch.getFiles()) {
                runOne(batch, file, pageCache, collected);
            }

            long succeeded = batch.getFiles().stream()
                    .filter(file -> "DONE".equals(file.getPhase()))
                    .count();
            if (succeeded != batch.getFiles().size()) {
                batch.addMessage("有文件失败（成功 " + succeeded + "/" + batch.getFiles().size()
                        + "），本批次跳过入库，避免用不完整数据覆盖库中已有值");
            }
        } catch (RuntimeException ex) {
            log.error("批次 {} 异常终止", batch.getBatchNo(), ex);
            batch.markImportFailed(rootMessage(ex));
            batch.addMessage("批次异常终止：" + rootMessage(ex));
        } finally {
            synchronized (batch) {
                try {
                    if (batch.getCollectLogId() == null) {
                        batch.finish();
                    } else {
                        transactions.executeWithoutResult(tx -> {
                            if (batch.getFiles().stream().allMatch(f -> "DONE".equals(f.getPhase()))) {
                                persist(batch, collected);
                            }
                            batch.finish();
                            finishCollectLog(batch, startedAt);
                        });
                    }
                } catch (RuntimeException failure) {
                    log.error("批次 {} 写入或收尾失败", batch.getBatchNo(), failure);
                    batch.setImportResult(null);
                    batch.markImportFailed("天气与日志事务失败，已回滚");
                    batch.finish();
                    try {
                        finishCollectLog(batch, startedAt);
                    } catch (RuntimeException logFailure) {
                        log.error("批次 {} 无法写入失败状态", batch.getBatchNo(), logFailure);
                    }
                }
            }
            log.info("批次 {} 结束，状态 {}，collectLogId={}", batch.getBatchNo(),
                    batch.getStatus(), batch.getCollectLogId());
        }
    }

    private void runOne(BatchState batch, FileTaskState file, Map<String, List<String>> pageCache,
                        Map<String, Map<LocalDate, Double>> collected) {
        CollectProperties.Source source;
        try {
            source = props.findSource(file.getCode());
        } catch (RuntimeException ex) {
            fail(batch, file, "读取数据源配置失败", ex);
            return;
        }

        // 1) 解析资料一线通资源目录
        batch.setCurrentStep(file.getCode() + " 解析资源目录");
        file.setPhase("RESOLVING");
        CatalogResolver.Resolution resolution;
        try {
            resolution = resolver.resolve(source, fetcher, pageCache);
        } catch (RuntimeException ex) {
            fail(batch, file, "解析资源目录失败", ex);
            return;
        }
        file.setResolveStrategy(resolution.strategy());
        file.setResolvedUrl(resolution.url());
        batch.addMessage("[" + file.getCode() + "] " + resolution.strategy()
                + "：" + resolution.note());

        // 2) 下载官方 CSV
        batch.setCurrentStep(file.getCode() + " 下载官方文件");
        file.setPhase("DOWNLOADING");
        HttpFetcher.FetchResult result;
        try {
            result = fetcher.fetch(resolution.url());
        } catch (RuntimeException ex) {
            if (ex instanceof HttpFetcher.FetchException failure) {
                file.setAttempts(failure.attempts());
                file.setHttpStatus(failure.status());
            }
            fail(batch, file, "下载失败", ex);
            return;
        }
        file.setHttpStatus(result.status());
        file.setFinalUrl(result.finalUrl());
        file.setBytes(result.body().length);
        file.setAttempts(result.attempts());
        file.setDownloadMs(result.durationMs());

        String expectedFile = "/daily_HKO_" + file.getCode() + "_ALL.csv";
        if (!URI.create(result.finalUrl()).getPath().endsWith(expectedFile)) {
            fail(batch, file, "数据源核对失败", new IllegalStateException("预期总站文件 " + expectedFile));
            return;
        }

        if (props.isCacheEnabled()) {
            cacheRaw(batch, file, result);
        }

        batch.setCurrentStep(file.getCode() + " 解析 CSV");
        file.setPhase("PARSING");
        long parseStarted = System.nanoTime();
        try {
            CsvDailyParser.ParseResult parsed =
                    parser.parse(result.body(), props.getStartYear(), props.getEndYear());
            CsvDailyParser.ParseSummary summary = parsed.summary();
            long parseMs = (System.nanoTime() - parseStarted) / 1_000_000L;
            file.applyParse(summary, parseMs);
            collected.put(file.getCode(), parsed.values());
            batch.addMessage("[" + file.getCode() + "] 解析完成：有效 " + summary.rowsInRange()
                    + " 行，日期 " + summary.minDate() + " ~ " + summary.maxDate()
                    + "，缺测 " + summary.missingValues() + " 行，非数值 " + summary.badValues()
                    + " 行，重复日期 " + summary.duplicateDates() + " 行");
        } catch (RuntimeException ex) {
            fail(batch, file, "解析 CSV 失败", ex);
            return;
        }

        file.setPhase("DONE");
    }

    private void cacheRaw(BatchState batch, FileTaskState file, HttpFetcher.FetchResult result) {
        try {
            Path dir = Paths.get(props.getCacheDir(), batch.getBatchNo());
            Files.createDirectories(dir);
            Path target = dir.resolve(safeFileName(result.finalUrl(), file.getCode()));
            Files.write(target, result.body());
            file.setCachedFile(target.toString());
        } catch (IOException ex) {
            batch.addMessage("[" + file.getCode() + "] 原始文件缓存失败（不影响本轮解析）："
                    + rootMessage(ex));
        }
    }

    /** 从最终 URL 取文件名并做白名单字符替换，避免路径穿越。 */
    private String safeFileName(String url, String code) {
        String name = "";
        try {
            String path = URI.create(url).getPath();
            if (path != null && !path.isBlank()) {
                int slash = path.lastIndexOf('/');
                name = slash >= 0 ? path.substring(slash + 1) : path;
            }
        } catch (IllegalArgumentException ignored) {
            // 保持空名，走兜底
        }
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (name.isBlank()) {
            name = "daily_HKO_" + code + "_ALL.csv";
        }
        if (!name.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            name = name + ".csv";
        }
        return name;
    }

    private void fail(BatchState batch, FileTaskState file, String stage, RuntimeException ex) {
        String message = stage + "：" + rootMessage(ex);
        file.setError(message);
        file.setPhase("FAILED");
        batch.addMessage("[" + file.getCode() + "] " + message);
        log.warn("[{}] {} {}", batch.getBatchNo(), file.getCode(), message);
    }

    private String newBatchNo() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 4);
        return BATCH_FORMAT.format(Instant.now()) + "-" + suffix;
    }

    private void persist(BatchState batch, Map<String, Map<LocalDate, Double>> collected) {
        Long collectLogId = batch.getCollectLogId();
        if (collectLogId == null) {
            return;
        }
        batch.setCurrentStep("按日期合并并入库");
        batch.addMessage("开始合并：按「站点+日期」去重后写入 weather_daily");
        LocalDate from = LocalDate.of(props.getStartYear(), 1, 1);
        LocalDate to = LocalDate.of(props.getEndYear(), 12, 31);
        ImportResult result = importService.persist(collected, from, to, collectLogId);
        batch.setImportResult(result);

    }

    private void finishCollectLog(BatchState batch, LocalDateTime startedAt) {
        Long logId = batch.getCollectLogId();
        if (logId == null) {
            return;
        }
        int fetched = 0, badDates = 0, duplicates = 0, succeededFiles = 0;
        for (FileTaskState file : batch.getFiles()) {
            if (file.getRowsParsed() != null) fetched += file.getRowsParsed();
            if (file.getBadDateRows() != null) badDates += file.getBadDateRows();
            if (file.getDuplicateDates() != null) duplicates += file.getDuplicateDates();
            if ("DONE".equals(file.getPhase())) succeededFiles++;
        }

        ImportResult result = batch.getImportResult();
        int inserted = result == null ? 0 : result.inserted();
        int updated = result == null ? 0 : result.updated();
        int unchanged = result == null ? 0 : result.unchanged();
        int invalid = result == null ? 0 : result.invalid();
        int mergedDates = result == null ? 0 : result.mergedDates();
        int skipped = unchanged + duplicates;
        int failed = badDates + invalid;

        LocalDateTime finishedAt = LocalDateTime.now(HONG_KONG);
        CollectLog update = new CollectLog();
        update.setId(logId);
        update.setFinishedAt(finishedAt);
        update.setStatus(batch.getStatus());
        update.setSuccessFiles(succeededFiles);
        update.setFetchedRows(fetched);
        update.setInsertedRows(inserted);
        update.setUpdatedRows(updated);
        update.setSkippedRows(skipped);
        update.setFailedRows(failed);
        update.setDurationMs((int) Duration.between(startedAt, finishedAt).toMillis());

        String summary = "合并 " + mergedDates + " 天；新增 " + inserted + "，更新 " + updated
                + "，未变化 " + unchanged + "，文件内重复 " + duplicates + "，失败（日期非法 "
                + badDates + " + 无效行 " + invalid + "）";
        String reason = batch.getFailureReason();
        update.setMessage(truncate(reason == null ? summary : summary + "；原因：" + reason, 500));

        if (collectLogMapper.finish(update) != 1) {
            throw new IllegalStateException("未更新批次日志");
        }
    }

    private String truncate(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength - 1) + "…";
    }

    /** 只淘汰已结束的旧批次，始终保留运行中的批次。 */
    private void prune() {
        int keep = Math.max(1, props.getMaxBatchesRetained());
        if (batches.size() <= keep) {
            return;
        }
        int overflow = batches.size() - keep;
        List<BatchState> removable = batches.values().stream()
                .filter(state -> state.getFinishedAt() != null)
                .sorted(Comparator.comparing(BatchState::getStartedAt))
                .toList();
        for (BatchState state : removable) {
            if (overflow-- <= 0) {
                break;
            }
            batches.remove(state.getBatchNo());
        }
    }

    private String rootMessage(Throwable ex) {
        Throwable cause = ex;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String text = cause.getClass().getSimpleName() + ": " + cause.getMessage();
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }
}
