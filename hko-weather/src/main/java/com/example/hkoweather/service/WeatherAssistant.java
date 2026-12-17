package com.example.hkoweather.service;

import com.example.hkoweather.common.ApiException;
import com.example.hkoweather.service.ClimateService.DayLink;
import com.example.hkoweather.service.WeatherIntentModel.Intent;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class WeatherAssistant {
    public record Answer(String mode, String text, List<DayLink> records, WeatherStatistics.Summary summary) {}
    private static final Pattern DATE = Pattern.compile("(?<!\\d)(\\d{4})[-/.年]\\s*(\\d{1,2})(?:[-/.月]\\s*(\\d{1,2})(?:日|号)?)?月?(?!\\d)");
    private static final Set<String> TYPES = Set.of("day","month","compare","stats","source","favorite","help","unsupported");
    private static final String HELP = "可查香港总站 2020–2024 年的气温、湿度和气压。试问“哪个月平均气温最高？”或“2024年哪天温差最大？”";
    private final ClimateService climate;
    private final WeatherIntentModel model;

    public WeatherAssistant(ClimateService climate, WeatherIntentModel model) {
        this.climate = climate;
        this.model = model;
    }

    public Answer ask(String question) {
        Intent intent = model.classify(question);
        boolean online = intent != null && TYPES.contains(intent.kind());
        String mode = online ? "DeepSeek 解析" : model.configured() ? "模型暂不可用 · 本地解析" : "本地解析";
        question = StatisticsQuery.normalize(question);
        if (!online) intent = localIntent(question);
        var links = new ArrayList<DayLink>();
        String text;
        try {
            if (StatisticsQuery.unsupported(question)) return new Answer(mode,HELP,List.of(),null);
            var plan = StatisticsQuery.parse(question,intent);
            if (plan != null) {
                var summary = climate.statistics(plan);
                for (var entry:summary.entries()) {
                    if (entry.id()!=null) links.add(new DayLink(entry.id(),java.time.LocalDate.parse(entry.period())));
                }
                return new Answer(mode,summary.text(),List.copyOf(links),summary);
            }
            if ("stats".equals(intent.kind()) || "compare".equals(localIntent(question).kind()))
                intent = localIntent(question);
            text = answer(intent, question, links);
        } catch (ApiException ex) {
            text = ex.getMessage();
        }
        return new Answer(mode, text, List.copyOf(links),null);
    }

    private String answer(Intent intent, String question, List<DayLink> links) {
        return switch (intent.kind()) {
            case "day" -> {
                if (!specified(intent.first(), question, true)) yield HELP;
                var day = climate.day(intent.first());
                if (day == null) yield "总站在 " + intent.first() + " 没有已入库记录。";
                links.add(new DayLink(day.getId(), day.getObsDate()));
                yield day.getObsDate() + " 香港总站：平均气温 " + value(day.getTempC(),"℃")
                        + "，最高 " + value(day.getMaxtC(),"℃") + "，最低 " + value(day.getMintC(),"℃")
                        + "，平均相对湿度 " + value(day.getRhPct(),"%") + "，平均气压 " + value(day.getMslpHpa(),"hPa") + "。";
            }
            case "month" -> specified(intent.first(),question,false) ? describe(climate.month(intent.first()),links) : HELP;
            case "compare" -> {
                if (!specified(intent.first(),question,false) || !specified(intent.second(),question,false)) yield HELP;
                var c = climate.compare(intent.first(),intent.second());
                String first = describe(c.first(),links);
                if (intent.first().equals(intent.second())) yield "两个输入为同一月份。" + first;
                String detail = first + "\n" + describe(c.second(),links);
                BigDecimal diff = c.differenceC();
                if (diff == null) yield detail + "\n有月份缺测，无法比较月均温。";
                if (diff.signum() == 0) yield detail + "\n两月均温在 0.1 ℃ 精度下相同。";
                yield detail + "\n按月均温，" + (diff.signum()>0 ? intent.first() : intent.second()) + " 高 " + value(diff.abs(),"℃") + "。";
            }
            case "favorite" -> "点开日期进入单日详情，填写可选备注后点“收藏”。在“收藏与采集日志”页可查询、改备注或取消收藏。";
            case "source" -> "观测由香港天文台经资料一线通发布。系统按总站和日期合并五项指标；每个日期详情附官方来源链接和写入批次。";
            default -> HELP;
        };
    }

    private boolean specified(String date,String question,boolean day) {
        return date != null && date.matches(day ? "\\d{4}-\\d{2}-\\d{2}" : "\\d{4}-\\d{2}") && question.contains(date.substring(0,4));
    }

    private String describe(ClimateService.Month month,List<DayLink> links) {
        links.addAll(month.peakDays());
        String dates = String.join("、",month.peakDays().stream().map(p -> p.date().toString()).toList());
        return month.month() + " 月均温 " + value(month.meanC(),"℃") + "（有效 " + month.validDays() + "/" + month.calendarDays()
                + " 天），最高气温 " + value(month.highestC(),"℃") + (dates.isEmpty() ? "" : "，出现在 " + dates) + "。";
    }

    private String value(BigDecimal value,String unit) { return value == null ? "缺测" : value.toPlainString()+" "+unit; }

    static Intent localIntent(String question) {
        if (StatisticsQuery.unsupported(question)) return new Intent("unsupported","","");
        if (question.contains("来源") || question.contains("数据源")) return new Intent("source","","");
        if (question.contains("收藏") || question.contains("备注")) return new Intent("favorite","","");
        var dates = new ArrayList<String>();
        var match = DATE.matcher(question);
        while (match.find()) {
            String date = "%s-%02d".formatted(match.group(1),Integer.parseInt(match.group(2)));
            if (match.group(3) != null) date += "-%02d".formatted(Integer.parseInt(match.group(3)));
            dates.add(date);
        }
        if (dates.size()==1) {
            String d = dates.getFirst();
            if (d.length()==7 && (question.contains("湿度") || question.contains("气压"))) return new Intent("unsupported","","");
            return new Intent(d.length()==10 ? "day":"month",d,"");
        }
        if (dates.size()==2 && dates.stream().allMatch(d -> d.length()==7)) return new Intent("compare",dates.get(0),dates.get(1));
        return new Intent("help","","");
    }
}
