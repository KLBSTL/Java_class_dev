package com.example.hkoweather.service;

import com.example.hkoweather.common.ApiException;
import com.example.hkoweather.config.CollectProperties;
import com.example.hkoweather.domain.WeatherDaily;
import com.example.hkoweather.mapper.WeatherDailyMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class ClimateService {
    public record DayLink(long id, LocalDate date) {}
    public record Month(String month, int calendarDays, int validDays, BigDecimal meanC,
                        BigDecimal highestC, List<DayLink> peakDays) {}
    public record Comparison(Month first, Month second, BigDecimal differenceC) {}

    private final WeatherDailyMapper mapper;
    private final CollectProperties config;

    public ClimateService(WeatherDailyMapper mapper, CollectProperties config) {
        this.mapper = mapper;
        this.config = config;
    }

    private void checkYear(int year) {
        if (year < config.getStartYear() || year > config.getEndYear()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "观测范围为 " + config.getStartYear() + " 至 " + config.getEndYear() + " 年");
        }
    }

    public WeatherStatistics.Summary statistics(StatisticsQuery query) {
        var periods = query.periods().isEmpty()
                ? List.of(new StatisticsQuery.Span(LocalDate.of(config.getStartYear(),1,1),
                        LocalDate.of(config.getEndYear(),12,31))) : query.periods();
        LocalDate from = periods.stream().map(StatisticsQuery.Span::from).min(LocalDate::compareTo).orElseThrow();
        LocalDate to = periods.stream().map(StatisticsQuery.Span::to).max(LocalDate::compareTo).orElseThrow();
        checkYear(from.getYear());
        checkYear(to.getYear());
        var rows = mapper.selectRange(WeatherImportService.STATION_CODE, from, to);
        return WeatherStatistics.calculate(query, periods, rows);
    }

    public WeatherDaily day(String input) {
        try {
            LocalDate date = LocalDate.parse(input);
            checkYear(date.getYear());
            return mapper.selectRange(WeatherImportService.STATION_CODE, date, date).stream().findFirst().orElse(null);
        } catch (DateTimeException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请输入有效日期，例如 2024-02-29");
        }
    }

    public Month month(String input) {
        YearMonth month;
        try {
            month = YearMonth.parse(input);
        } catch (DateTimeException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请输入有效年月，例如 2024-07");
        }
        checkYear(month.getYear());
        var rows = mapper.selectRange(WeatherImportService.STATION_CODE, month.atDay(1), month.atEndOfMonth());
        var means = rows.stream().map(WeatherDaily::getTempC).filter(Objects::nonNull).toList();
        BigDecimal mean = means.isEmpty() ? null : means.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(means.size()), 1, RoundingMode.HALF_UP);
        BigDecimal peak = rows.stream().map(WeatherDaily::getMaxtC).filter(Objects::nonNull)
                .max(BigDecimal::compareTo).orElse(null);
        var peaks = rows.stream().filter(r -> peak != null && r.getMaxtC() != null && peak.compareTo(r.getMaxtC()) == 0)
                .map(r -> new DayLink(r.getId(), r.getObsDate())).toList();
        return new Month(month.toString(), month.lengthOfMonth(), means.size(), mean, peak, peaks);
    }

    public Comparison compare(String first, String second) {
        Month a = month(first);
        Month b = first.equals(second) ? a : month(second);
        BigDecimal delta = a.meanC() == null || b.meanC() == null ? null : a.meanC().subtract(b.meanC());
        return new Comparison(a, b, delta);
    }
}
