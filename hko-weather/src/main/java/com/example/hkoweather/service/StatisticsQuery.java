package com.example.hkoweather.service;

import com.example.hkoweather.common.ApiException;
import com.example.hkoweather.domain.WeatherDaily;
import com.example.hkoweather.service.WeatherIntentModel.Intent;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

/** 白名单统计计划。日期、阈值和数量从用户原文解析，模型不能指定 SQL 或数据来源。 */
record StatisticsQuery(Metric metric, Group group, Op op, List<Span> periods, int limit, Threshold threshold,
                       int monthFilter) {
    enum Group { DAY, MONTH, YEAR, CALENDAR, ANNUAL_PEAK, ALL }
    enum Op { HIGH, LOW, MEAN }

    enum Metric {
        OBSERVATIONS("观测天数","天",d -> BigDecimal.ONE),
        TEMP("日均温","℃",WeatherDaily::getTempC),
        HIGH("日最高气温","℃",WeatherDaily::getMaxtC),
        LOW("日最低气温","℃",WeatherDaily::getMintC),
        HUMIDITY("相对湿度","%",WeatherDaily::getRhPct),
        PRESSURE("气压","hPa",WeatherDaily::getMslpHpa),
        SPREAD("日温差","℃", d -> d.getMaxtC()==null || d.getMintC()==null
                ? null : d.getMaxtC().subtract(d.getMintC()));

        final String label, unit;
        final Function<WeatherDaily,BigDecimal> read;

        Metric(String label, String unit, Function<WeatherDaily,BigDecimal> read) {
            this.label=label;
            this.unit=unit;
            this.read=read;
        }
    }

    record Span(LocalDate from, LocalDate to) {
        boolean contains(LocalDate d) { return !d.isBefore(from) && !d.isAfter(to); }
        int days() { return (int)(to.toEpochDay()-from.toEpochDay()+1); }
        String label() {
            if (from.equals(to)) return from.toString();
            if (from.getDayOfYear()==1 && to.getDayOfYear()==to.lengthOfYear()) {
                return (from.getYear()==to.getYear() ? "" : from.getYear()+"–")+to.getYear()+"年";
            }
            if (from.getDayOfMonth()==1 && to.getDayOfMonth()==to.lengthOfMonth()) {
                if (YearMonth.from(from).equals(YearMonth.from(to))) return monthLabel(from);
                return monthLabel(from)+"至"+monthLabel(to);
            }
            return from+" 至 "+to;
        }
        static String monthLabel(LocalDate d) { return d.getYear()+"年"+d.getMonthValue()+"月"; }
    }

    record Threshold(String sign,BigDecimal number) {
        boolean matches(BigDecimal value) {
            int cmp=value.compareTo(number);
            return switch(sign) {
                case "≥" -> cmp>=0;
                case "≤" -> cmp<=0;
                case ">" -> cmp>0;
                case "<" -> cmp<0;
                default -> throw new IllegalStateException("未知比较符");
            };
        }
    }

    private static final Pattern DATE = Pattern.compile(
        "(?<!\\d)((?:19|20|21)\\d{2})(?!\\d)(?:(?:年|[-/.])(\\d{1,2})(?!\\d)(?:月(?:(\\d{1,2})[日号])?|[-/.](\\d{1,2})(?!\\d))?|年)?");
    private static final Pattern LIMIT = Pattern.compile("(?:前|top|最[热冷高低湿干]的?)([一二两三四五六七八九十]|\\d{1,3})(?!\\d|月|度|℃)");
    private static final Pattern MONTH_NAME = Pattern.compile("(十二|十一|十|[一二三四五六七八九])月");
    private static final Pattern LOOSE_MONTH = Pattern.compile("(?<!\\d)(\\d{1,2})月");
    private static final Pattern BOUND = Pattern.compile(
        "(不低于|不少于|不小于|至少|达到|大于等于|>=|≥|不高于|不超过|至多|小于等于|<=|≤|超过|高于|大于|>|低于|少于|小于|<)(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern SUFFIX = Pattern.compile("(-?\\d+(?:\\.\\d+)?)(?:摄氏度|度|℃|°c|%|hpa|百帕)?(及?以上|及?以下)");
    private static final Pattern UNSUPPORTED = Pattern.compile(
        "降水|雨|风|雪|日照|预报|预测|未来|今天|明天|昨天|今年|去年|前年|本月|上月|上个月|下月|最近|近[一二三四五六七八九十\\d]+[天月年]|北京|上海|广州|深圳|南京|浦口|澳门|台北|空气质量|紫外线|能见度|体感|露点");

    static boolean unsupported(String question) { return UNSUPPORTED.matcher(question).find(); }

    static String normalize(String question) {
        String q=question.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+","").replace("哪一月","哪个月");
        q=MONTH_NAME.matcher(q).replaceAll(m->switch(m.group(1)){
            case "十一" -> "11月";
            case "十二" -> "12月";
            default -> "零一二三四五六七八九十".indexOf(m.group(1))+"月";
        });
        // “2024年7月和8月”及“2023和2024年7月”补齐原文省略的年月。
        return q.replaceAll("(\\d{4})年(\\d{1,2})月(与|和|、|到|至|~|～|-)(\\d{1,2})月", "$1年$2月$3$1年$4月")
                .replaceAll("(\\d{4})年?(与|和|、)(\\d{4})年(\\d{1,2})月", "$1年$4月$2$3年$4月");
    }

    static StatisticsQuery parse(String q, Intent intent) {
        if (unsupported(q) || q.contains("收藏") || q.contains("来源")) return null;
        var hint=intent.stats();
        var dates=periods(q);
        if (dates.size()==1 && dates.getFirst().days()==1) return null; // 保留单日观测卡

        if (q.matches(".*(季度|春季|夏季|秋季|冬季|春天|夏天|秋天|冬天|周末|工作日|上半年|下半年|同比|环比|中位数|标准差|连续).*"))
            throw invalid("请指定完整的年、月或日期范围，例如“2024年6月至8月平均气温”。");
        var looseMonth=LOOSE_MONTH.matcher(DATE.matcher(q).replaceAll(""));
        boolean hasMonth=looseMonth.find();
        int monthFilter=hasMonth ? Integer.parseInt(looseMonth.group(1)) : 0;
        if (hasMonth && (monthFilter<1 || monthFilter>12))
            throw invalid("月份必须在 1 至 12 之间。");
        if (monthFilter>0 && (looseMonth.find() || q.matches(".*\\d月\\d+[日号].*")))
            throw invalid("请写完整年份，例如“2024年7月和8月哪个更热？”");
        Threshold bound=threshold(q);
        Metric metric=metric(q,hint);
        if (metric==null) return null;
        if (metric==Metric.OBSERVATIONS)
            return new StatisticsQuery(metric, Group.ALL,Op.MEAN,dates,1,null,monthFilter);
        String orderWords=q.replaceAll("(?:平均|均值)(?:日)?最[高低]气?温|(?:日)?最[高低]气?温的?平均","");
        boolean cold=orderWords.matches(".*(最低|最冷|最凉|最干|最小|最少|偏低|低到高|最寒|最冻|最阴冷).*");
        boolean hot=orderWords.matches(".*(最高|最热|最暖|最湿|最潮|最大|最多|偏高|高到低|最炎热|最酷热|最闷热).*");
        boolean avg=q.matches(".*(平均|均温|均值|均湿|均压|均气温).*");
        var top=LIMIT.matcher(q);
        boolean explicitLimit=top.find();
        int limit=explicitLimit ? count(top.group(1)) : q.matches(".*(哪几|排名|排行).*") ? 3 : 1;

        boolean multi=dates.size()==2;
        boolean monthly=q.matches(".*(哪[一几]?个?月|(?<!\\d)月份|每个?月|各月|逐月|月均|个月|月度|按月|几月|(?<!\\d)月平均).*");
        boolean yearly=q.matches(".*(哪[一几]?个?年|年份|逐年|年均|每年|各年|年度|按年|(?<!\\d)年平均).*");
        boolean daily=q.matches(".*(哪[一几]?[天日]|日子|的[一那]?天|日期|几号|几日).*");
        boolean calendar=q.matches(".*(同月|相同月份|同一月份|按月份合并|多年平均|历年平均|通常|一般|几月).*")
                && !q.matches(".*哪几个月.*");
        boolean rank=hot || cold || limit>1 || explicitLimit;
        if (bound!=null) {
            if (q.matches(".*(月均|年均|多少个月|多少年|连续|最长).*")) throw invalid("目前可以统计满足条件的天数，请按天提问。");
            Op sign=bound.sign().startsWith("<") || bound.sign().equals("≤") ? Op.LOW : Op.HIGH;
            return new StatisticsQuery(temperature(metric,q,sign), Group.ALL, sign,dates,1,bound,monthFilter);
        }
        if (q.matches(".*(多少天|几天|天数).*") && !q.contains("哪几天"))
            throw invalid("请写明比较条件，例如“2024年最高气温达到35℃的有几天？”");
        if (hot && cold) throw invalid("请分开查询最高值和最低值。");

        // 两个明确月份的气温对比沿用原有的月均温、峰值与溯源链接。
        if (multi && metric==Metric.TEMP && dates.getFirst().days()<=31 && dates.getFirst().days()>1
                && dates.getLast().days()<=31 && dates.getLast().days()>1) return null;
        Group group;
        if (multi) group=Group.ALL;
        else if (daily && rank) group=Group.DAY;
        else if (monthly && rank && q.matches(".*(各年|每年|逐年|每一年|各个年份).*")) group=Group.ANNUAL_PEAK;
        else if (monthFilter>0 && yearly && rank) group=Group.MONTH;
        else if (monthly && rank) group=calendar && (dates.isEmpty() || dates.getFirst().days()>366)
                ? Group.CALENDAR : Group.MONTH;
        else if (yearly && rank) group=Group.YEAR;
        else if (rank) group=Group.DAY;
        else if (avg || !dates.isEmpty() || monthFilter>0 || q.contains("多少")) group=Group.ALL;
        else if (hint!=null) group=hint.group();
        else return null;

        Op op=cold ? Op.LOW : hot || rank ? Op.HIGH : !avg && hint!=null ? hint.op() : Op.MEAN;
        if (multi || group==Group.ALL) op=Op.MEAN;
        if (op==Op.MEAN && group!=Group.ALL) throw invalid("请说明要比较最高值还是最低值。");
        if (group==Group.DAY) metric=temperature(metric,q,op);
        if (group==Group.ALL && dates.size()==1 && dates.getFirst().days()<=31 && metric==Metric.TEMP && !avg)
            return null;
        return new StatisticsQuery(metric,group,op,dates,limit,null,monthFilter);
    }

    private static Metric metric(String q, WeatherIntentModel.StatHint hint) {
        if (q.matches(".*(多少条|几条|数据量|观测天数|数据范围|时间范围|覆盖时间|多少天的?(观测|记录|数据)|记录了多少天).*")
                && !q.matches(".*(超过|高于|低于|达到|以上|以下).*")) return Metric.OBSERVATIONS;
        if (q.matches(".*(平均(日)?最高气?温|最高气?温的?平均).*")) return Metric.HIGH;
        if (q.matches(".*(平均(日)?最低气?温|最低气?温的?平均).*")) return Metric.LOW;
        if (q.matches(".*(湿度|潮湿|干燥|最湿|最干|最潮|湿润|均湿).*")) return Metric.HUMIDITY;
        if (q.contains("气压") || q.contains("均压")) return Metric.PRESSURE;
        if (q.contains("温差")) return Metric.SPREAD;
        if (q.matches(".*(温|最热|最冷|最暖|最凉|更热|更冷|更暖|哪个热|哪个冷|炎热|酷热|寒冷|℃|摄氏度|\\d度).*")) return Metric.TEMP;
        return hint==null ? null : hint.metric();
    }

    private static Metric temperature(Metric metric,String q,Op op) {
        if (metric!=Metric.TEMP || q.matches(".*(平均|均温|均值|均气温).*")) return metric;
        if (q.matches(".*(最高气?温|最高温度|高温).*")) return Metric.HIGH;
        if (q.matches(".*(最低气?温|最低温度|低温).*")) return Metric.LOW;
        return op==Op.LOW ? Metric.LOW : Metric.HIGH;
    }

    private static int count(String n) {
        int value=Character.isDigit(n.charAt(0)) ? Integer.parseInt(n) : "零一二三四五六七八九十".indexOf(n.replace('两','二'));
        if (value<1 || value>10) throw invalid("请查询前 1 至 10 名。");
        return value;
    }

    private static Threshold threshold(String q) {
        var prefix=BOUND.matcher(q);
        var suffix=SUFFIX.matcher(q);
        if (prefix.find()) {
            String sign=switch(prefix.group(1)) {
                case "高于","大于","超过",">" -> ">";
                case "低于","小于","少于","<" -> "<";
                case "不高于","不超过","至多","小于等于","<=","≤" -> "≤";
                default -> "≥";
            };
            if (prefix.end()<q.length() && q.charAt(prefix.end())=='年') return null;
            return new Threshold(sign,new BigDecimal(prefix.group(2)));
        }
        if (suffix.find()) return new Threshold(suffix.group(2).endsWith("上") ? "≥":"≤",new BigDecimal(suffix.group(1)));
        return null;
    }

    // 支持单个年份、年月、连续区间或两个并列时段。只在没有指定时间时才默认使用全库。
    private static List<Span> periods(String q) {
        var match=DATE.matcher(q);
        var dates=new ArrayList<Span>();
        try {
            while (match.find()) {
                int y=Integer.parseInt(match.group(1));
                if (match.group(2)==null) {
                    dates.add(new Span(LocalDate.of(y,1,1),LocalDate.of(y,12,31)));
                } else {
                    var month=YearMonth.of(y,Integer.parseInt(match.group(2)));
                    String day=match.group(3)!=null ? match.group(3) : match.group(4);
                    if (day==null) dates.add(new Span(month.atDay(1),month.atEndOfMonth()));
                    else {
                        var d=month.atDay(Integer.parseInt(day));
                        dates.add(new Span(d,d));
                    }
                }
            }
        } catch (DateTimeException ex) { throw invalid("请输入有效的年月或日期，例如 2024-02-29。"); }
        if (dates.size()>2) throw invalid("请指定一个连续时段，或比较两个时段。");
        if (dates.size()==2 && q.matches(".*\\d[年月日号]?(?:到|至|[-~～—–]+)\\d{4}.*")) {
            var span=new Span(dates.getFirst().from(),dates.getLast().to());
            if (span.from().isAfter(span.to())) throw invalid("起始时间不能晚于结束时间。");
            return List.of(span);
        }
        return List.copyOf(dates);
    }

    static ApiException invalid(String message) { return new ApiException(HttpStatus.BAD_REQUEST,message); }
}
