package com.example.hkoweather.collect;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析官方逐日 CSV：跳过说明行、定位 Year/Month/Day/Value 表头、统计有效行。
 * 说明：假定字段不跨行（官方文件满足），中文说明行即使编码不同也不影响 ASCII 表头识别。
 */
@Component
public class CsvDailyParser {

    private static final Set<String> MISSING_TOKENS = Set.of(
            "", "-", "--", "***", "n/a", "na", "null", "none", "trace", "m", "##", "//");
    private static final Pattern NUMBER =
            Pattern.compile("^[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)");

    public ParseResult parse(byte[] payload, int startYear, int endYear) {
        String text = new String(payload, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        String[] lines = text.split("\r\n|\n|\r", -1);

        int headerIndex = -1;
        List<String> header = null;
        for (int i = 0; i < Math.min(lines.length, 200); i++) {
            if (lines[i] == null || lines[i].isBlank()) {
                continue;
            }
            List<String> fields = splitCsvLine(lines[i]);
            Set<String> normalized = new HashSet<>();
            for (String field : fields) {
                normalized.add(normalize(field));
            }
            if (normalized.containsAll(Set.of("year", "month", "day", "value"))) {
                headerIndex = i;
                header = fields;
                break;
            }
        }
        if (headerIndex < 0) {
            throw new IllegalStateException("未找到含 Year/Month/Day/Value 的表头行");
        }

        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            index.putIfAbsent(normalize(header.get(i)), i);
        }
        int idxYear = index.get("year");
        int idxMonth = index.get("month");
        int idxDay = index.get("day");
        int idxValue = index.get("value");
        int idxComplete = index.getOrDefault("datacompleteness", -1);

        int dataLines = 0, validDates = 0, inRange = 0, outOfRange = 0, badDates = 0;
        int numericValues = 0, missingValues = 0, badValues = 0, duplicates = 0;
        LocalDate minDate = null, maxDate = null;
        Set<LocalDate> seen = new HashSet<>();
        Map<LocalDate, Double> values = new HashMap<>();

        for (int i = headerIndex + 1; i < lines.length; i++) {
            String line = lines[i];
            if (line == null || line.isBlank()) {
                continue;
            }
            List<String> fields = splitCsvLine(line);
            if (fields.size() == 1 && (line.startsWith("*** ") || line.startsWith("# ")
                    || line.startsWith("C "))) {
                continue;
            }
            dataLines++;
            Integer year = intAt(fields, idxYear);
            Integer month = intAt(fields, idxMonth);
            Integer day = intAt(fields, idxDay);
            if (year == null || month == null || day == null) {
                if (year == null || (year >= startYear && year <= endYear)) {
                    badDates++;
                }
                continue;
            }

            LocalDate date;
            try {
                date = LocalDate.of(year, month, day);
            } catch (DateTimeException ex) {
                if (year >= startYear && year <= endYear) {
                    badDates++;
                }
                continue;
            }
            validDates++;

            if (date.getYear() < startYear || date.getYear() > endYear) {
                outOfRange++;
                continue;
            }
            inRange++;
            if (!seen.add(date)) {
                duplicates++;
            }
            if (minDate == null || date.isBefore(minDate)) {
                minDate = date;
            }
            if (maxDate == null || date.isAfter(maxDate)) {
                maxDate = date;
            }

            String raw = stringAt(fields, idxValue);
            String compact = raw.replace("\u00a0", " ").trim();
            String lower = compact.toLowerCase(Locale.ROOT);
            Matcher numberMatcher = NUMBER.matcher(compact);
            Double numeric = null;
            if (MISSING_TOKENS.contains(lower) || (idxComplete >= 0
                    && !"C".equalsIgnoreCase(stringAt(fields, idxComplete).trim()))) {
                missingValues++;
            } else if (numberMatcher.matches()) {
                try {
                    numeric = Double.parseDouble(numberMatcher.group());
                    if (Double.isFinite(numeric)) {
                        numericValues++;
                    } else {
                        numeric = null;
                        badValues++;
                    }
                } catch (NumberFormatException ex) {
                    badValues++;
                }
            } else {
                badValues++;
            }
            if (!values.containsKey(date) || (values.get(date) == null && numeric != null)) {
                values.put(date, numeric);
            }
        }

        if (numericValues == 0) {
            throw new IllegalArgumentException("目标年份内没有有效观测值");
        }
        ParseSummary summary = new ParseSummary(lines.length, dataLines, validDates, inRange,
                outOfRange, badDates, numericValues, missingValues, badValues, duplicates,
                minDate, maxDate, String.join(",", header));
        return new ParseResult(summary, values);
    }

    static List<String> splitCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else if (ch == '"') {
                inQuotes = true;
            } else if (ch == ',') {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        fields.add(current.toString());
        return fields;
    }

    static String normalize(String name) {
        if (name == null) {
            return "";
        }
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private Integer intAt(List<String> fields, int index) {
        if (index < 0 || index >= fields.size()) {
            return null;
        }
        String raw = fields.get(index);
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String stringAt(List<String> fields, int index) {
        if (index < 0 || index >= fields.size() || fields.get(index) == null) {
            return "";
        }
        return fields.get(index);
    }

    public record ParseResult(ParseSummary summary, Map<LocalDate, Double> values) {
    }

    public record ParseSummary(int totalLines, int dataLines, int validDateRows, int rowsInRange,
                               int rowsOutOfRange, int badDateRows, int numericValues,
                               int missingValues, int badValues, int duplicateDates,
                               LocalDate minDate, LocalDate maxDate, String headerLine) {
    }
}
