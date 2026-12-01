package com.example.hkoweather.service;

import com.example.hkoweather.config.CollectProperties;
import com.example.hkoweather.domain.WeatherDaily;
import com.example.hkoweather.dto.ImportResult;
import com.example.hkoweather.mapper.WeatherDailyMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 把五个数据集的解析结果按「站点 + 日期」合并、去重，再分类入库。
 * 统计口径：新增=库中不存在；更新=存在且值变化；未变化=存在且完全一致（不写库）。
 */
@Service
public class WeatherImportService {

    private static final Logger log = LoggerFactory.getLogger(WeatherImportService.class);

    public static final String STATION_CODE = "HKO";
    public static final String STATION_NAME = "香港天文台总部";

    private final WeatherDailyMapper weatherDailyMapper;
    private final CollectProperties props;

    public WeatherImportService(WeatherDailyMapper weatherDailyMapper, CollectProperties props) {
        this.weatherDailyMapper = weatherDailyMapper;
        this.props = props;
    }

    @Transactional(rollbackFor = Exception.class)
    public ImportResult persist(Map<String, Map<LocalDate, Double>> byCode,
                                LocalDate from, LocalDate to, Long collectLogId) {
        long startedNanos = System.nanoTime();

        Map<LocalDate, WeatherDaily> merged = merge(byCode, from, to, collectLogId);

        Map<LocalDate, WeatherDaily> existing = new HashMap<>();
        for (WeatherDaily row : weatherDailyMapper.selectRange(STATION_CODE, from, to)) {
            existing.put(row.getObsDate(), row);
        }

        List<WeatherDaily> toWrite = new ArrayList<>();
        int inserted = 0;
        int updated = 0;
        int unchanged = 0;
        int invalid = 0;

        for (WeatherDaily row : merged.values()) {
            if (isEmptyRow(row)) {
                invalid++;
                continue;
            }
            WeatherDaily old = existing.get(row.getObsDate());
            if (old == null) {
                inserted++;
                toWrite.add(row);
            } else if (differs(old, row)) {
                updated++;
                toWrite.add(row);
            } else {
                unchanged++;
            }
        }

        int chunkSize = Math.max(1, props.getImportChunkSize());
        int chunks = 0;
        for (int start = 0; start < toWrite.size(); start += chunkSize) {
            int end = Math.min(start + chunkSize, toWrite.size());
            weatherDailyMapper.upsertBatch(toWrite.subList(start, end));
            chunks++;
        }

        long elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000L;
        log.info("入库完成：合并 {} 天，新增 {}，更新 {}，未变化 {}，无效 {}，写入 {} 行/{} 片，{} ms",
                merged.size(), inserted, updated, unchanged, invalid, toWrite.size(), chunks, elapsedMs);
        return new ImportResult(merged.size(), inserted, updated, unchanged, invalid,
                toWrite.size(), chunks, elapsedMs);
    }

    // ------------------------------------------------------------------ //
    private Map<LocalDate, WeatherDaily> merge(Map<String, Map<LocalDate, Double>> byCode,
                                               LocalDate from, LocalDate to, Long collectLogId) {
        Set<LocalDate> dates = new TreeSet<>();
        for (Map<LocalDate, Double> values : byCode.values()) {
            dates.addAll(values.keySet());
        }

        Map<LocalDate, WeatherDaily> merged = new TreeMap<>();
        for (LocalDate date : dates) {
            if (date.isBefore(from) || date.isAfter(to)) {
                continue;
            }
            WeatherDaily row = new WeatherDaily();
            row.setStationCode(STATION_CODE);
            row.setStationName(STATION_NAME);
            row.setObsDate(date);
            row.setMaxtC(scale(byCode, "MAXT", date, 1));
            row.setTempC(scale(byCode, "TEMP", date, 1));
            row.setMintC(scale(byCode, "MINT", date, 1));
            row.setRhPct(scale(byCode, "RH", date, 1));
            row.setMslpHpa(scale(byCode, "MSLP", date, 2));
            row.setMissingFields(missingFields(row));
            row.setSourceUrl(props.getSourcePageUrl());
            row.setCollectLogId(collectLogId);
            merged.put(date, row);
        }
        return merged;
    }

    /** 按列精度四舍五入，保证「写库值」与「下次读回值」一致，避免误判为更新。 */
    private BigDecimal scale(Map<String, Map<LocalDate, Double>> byCode, String code,
                             LocalDate date, int scale) {
        Map<LocalDate, Double> values = byCode.get(code);
        if (values == null) {
            return null;
        }
        Double raw = values.get(date);
        return raw == null ? null : BigDecimal.valueOf(raw).setScale(scale, RoundingMode.HALF_UP);
    }

    private String missingFields(WeatherDaily row) {
        List<String> missing = new ArrayList<>();
        if (row.getMaxtC() == null) missing.add("maxt");
        if (row.getTempC() == null) missing.add("temp");
        if (row.getMintC() == null) missing.add("mint");
        if (row.getRhPct() == null) missing.add("rh");
        if (row.getMslpHpa() == null) missing.add("mslp");
        return missing.isEmpty() ? null : String.join(";", missing);
    }

    private boolean isEmptyRow(WeatherDaily row) {
        return row.getMaxtC() == null && row.getTempC() == null && row.getMintC() == null
                && row.getRhPct() == null && row.getMslpHpa() == null;
    }

    private boolean differs(WeatherDaily oldRow, WeatherDaily newRow) {
        return !sameValue(oldRow.getMaxtC(), newRow.getMaxtC())
                || !sameValue(oldRow.getTempC(), newRow.getTempC())
                || !sameValue(oldRow.getMintC(), newRow.getMintC())
                || !sameValue(oldRow.getRhPct(), newRow.getRhPct())
                || !sameValue(oldRow.getMslpHpa(), newRow.getMslpHpa())
                || !Objects.equals(oldRow.getMissingFields(), newRow.getMissingFields());
    }

    /** BigDecimal.equals 对 scale 敏感，用 compareTo 比较数值。 */
    private boolean sameValue(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.compareTo(right) == 0;
    }
}
