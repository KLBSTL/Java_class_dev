package com.example.hkoweather.service;

import com.example.hkoweather.common.ApiException;
import com.example.hkoweather.common.PageResult;
import com.example.hkoweather.dto.WeatherRecordDetailResponse;
import com.example.hkoweather.dto.WeatherRecordResponse;
import com.example.hkoweather.mapper.WeatherDailyMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class WeatherQueryService {

    private static final Logger log = LoggerFactory.getLogger(WeatherQueryService.class);

    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_KEYWORD_LENGTH = 32;
    private static final Set<String> SORTS = Set.of("date_desc", "date_asc");
    private static final Pattern FULL_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern YEAR_MONTH = Pattern.compile("^\\d{4}-\\d{2}$");
    private static final Pattern YEAR = Pattern.compile("^\\d{4}$");

    private final WeatherDailyMapper weatherDailyMapper;

    public WeatherQueryService(WeatherDailyMapper weatherDailyMapper) {
        this.weatherDailyMapper = weatherDailyMapper;
    }

    /**
     * 关键词规则：
     * yyyy-MM-dd → 当天；yyyy-MM → 当月；yyyy → 当年；
     * 其他 → 站点代码/名称片段（! 转义 LIKE 通配符，防止 % _ 变成全表匹配）。
     */
    @Transactional(readOnly = true)
    public PageResult<WeatherRecordResponse> search(int page, int size, String keyword, String sort) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        String safeSort = normalizeSort(sort);
        KeywordFilter filter = parseKeyword(keyword);

        long total = weatherDailyMapper.countPage(filter.from(), filter.to(), filter.like());
        List<WeatherRecordResponse> list = List.of();
        long offset = (long) (safePage - 1) * safeSize;
        if (offset < total) {
            list = weatherDailyMapper.selectPage(filter.from(), filter.to(), filter.like(), safeSort, safeSize, offset);
        }
        log.debug("天气分页：page={}, size={}, keyword={}, sort={}, total={}",
                safePage, safeSize, keyword, safeSort, total);
        return PageResult.of(list, total, safePage, safeSize);
    }

    public WeatherRecordDetailResponse detail(long id) {
        WeatherRecordDetailResponse row = weatherDailyMapper.selectById(id);
        if (row == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "天气记录不存在：id=" + id);
        }
        return row;
    }

    // ------------------------------------------------------------------ //
    private KeywordFilter parseKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return new KeywordFilter(null, null, null);
        }
        String text = keyword.trim();
        if (text.length() > MAX_KEYWORD_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "关键词长度不能超过 " + MAX_KEYWORD_LENGTH + " 个字符");
        }
        try {
            if (FULL_DATE.matcher(text).matches()) {
                LocalDate date = LocalDate.parse(text);
                return new KeywordFilter(date, date, null);
            }
            if (YEAR_MONTH.matcher(text).matches()) {
                YearMonth month = YearMonth.parse(text);
                return new KeywordFilter(month.atDay(1), month.atEndOfMonth(), null);
            }
            if (YEAR.matcher(text).matches()) {
                int year = Integer.parseInt(text);
                if (year < 2000 || year > 2100) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "年份需在 2000~2100 之间");
                }
                return new KeywordFilter(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), null);
            }
        } catch (DateTimeParseException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "日期关键词无效：" + text);
        }
        return new KeywordFilter(null, null, escapeLike(text));
    }

    private String normalizeSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return "date_desc";
        }
        String normalized = sort.trim().toLowerCase(Locale.ROOT);
        if (!SORTS.contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "sort 仅支持 date_desc 或 date_asc");
        }
        return normalized;
    }

    private static String escapeLike(String input) {
        return input.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private record KeywordFilter(LocalDate from, LocalDate to, String like) {
    }
}
