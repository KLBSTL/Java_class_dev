package com.example.hkoweather.service;

import com.example.hkoweather.domain.WeatherDaily;
import com.example.hkoweather.service.StatisticsQuery.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

import static com.example.hkoweather.service.StatisticsQuery.invalid;

/** 用同一次只读查询返回的日观测计算统计量。每个有效日权重相同，最后一步才舍入。 */
public final class WeatherStatistics {
    private WeatherStatistics() {}

    public record Entry(String label, String value, String coverage, String period, Long id) {}
    public record Summary(String title, String scope, List<Entry> entries, String note) {
        String text() {
            var result=new StringBuilder(scope).append(" · ").append(title);
            for (var item:entries) {
                result.append("\n").append(item.label()).append("  ").append(item.value());
                if (!item.coverage().isEmpty()) result.append("（有效 ").append(item.coverage()).append("）");
            }
            if (!note.isEmpty()) result.append("\n").append(note);
            return result.toString();
        }
    }

    private static final class Bucket {
        final String label, period;
        int days, valid;
        BigDecimal sum=BigDecimal.ZERO;
        Long id;
        Bucket(String label,String period) { this.label=label; this.period=period; }

        // 交叉相乘比较两个均值，避免因展示精度造成错误并列。
        int compare(Bucket other) {
            return sum.multiply(BigDecimal.valueOf(other.valid)).compareTo(other.sum.multiply(BigDecimal.valueOf(valid)));
        }

        Entry entry(Metric metric,boolean daily) {
            int scale=daily && metric!=Metric.PRESSURE ? 1 : 2;
            String value=sum.divide(BigDecimal.valueOf(valid),scale,RoundingMode.HALF_UP).toPlainString()+" "+metric.unit;
            return new Entry(label,value,daily ? "" : valid+"/"+days+" 天",period,id);
        }
    }

    static Summary calculate(StatisticsQuery query, List<Span> periods, List<WeatherDaily> rows) {
        var metric=query.metric();
        if (query.threshold()!=null || metric==Metric.OBSERVATIONS) return count(query,periods,rows);
        var buckets=new LinkedHashMap<String,Bucket>();
        Group group=query.group();
        int missing=0;
        for (Span span:periods) {
            int expected=0;
            for (LocalDate d=span.from(); !d.isAfter(span.to()); d=d.plusDays(1)) {
                if (!eligible(d,query)) continue;
                expected++;
                Bucket bucket=bucketFor(group,d,span);
                buckets.putIfAbsent(bucket.label,bucket);
                buckets.get(bucket.label).days++;
            }
            int valid=0;
            for (WeatherDaily row:rows) {
                LocalDate d=row.getObsDate();
                if (!span.contains(d) || !eligible(d,query)) continue;
                BigDecimal value=metric.read.apply(row);
                if (value==null) continue;
                Bucket b=buckets.get(bucketFor(group,d,span).label);
                b.sum=b.sum.add(value);
                b.valid++;
                if (group==Group.DAY) b.id=row.getId();
                valid++;
            }
            if (group==Group.ALL && valid==0) throw invalid(span.label()+"的"+metric.label+"缺测或无记录，无法统计。");
            missing+=expected-valid;
        }
        var results=buckets.values().stream().filter(b->b.valid>0).toList();
        if (results.isEmpty()) throw invalid("所选时段的"+metric.label+"缺测或无记录，无法统计。");
        String metricName=group==Group.DAY ? metric.label : metric==Metric.TEMP ? "平均气温" : "平均"+metric.label;
        if (group==Group.ALL) {
            var items=results.stream().map(b->b.entry(metric,false)).toList();
            String comparison="";
            if (items.size()==2) {
                int cmp=results.getFirst().compare(results.getLast());
                comparison=cmp==0 ? "两段时间的均值相同。" : items.get(cmp>0?0:1).label()+"更高。";
            }
            return new Summary(metricName,items.size()==1?"时段统计"+filterLabel(query):"时段对比",items,comparison);
        }

        Comparator<Bucket> order=Bucket::compare;
        if (query.op()==Op.HIGH) order=order.reversed();
        List<Bucket> ranked=new ArrayList<>();
        boolean tied;
        if (group==Group.ANNUAL_PEAK) {
            var years=results.stream().collect(Collectors.groupingBy(b->b.period.substring(0,4),
                    LinkedHashMap::new,Collectors.toList()));
            tied=false;
            for (var months:years.values()) {
                var selected=top(months,order,query.limit());
                tied|=selected.size()>query.limit();
                ranked.addAll(selected);
            }
        } else {
            ranked=top(results,order,query.limit());
            tied=ranked.size()>query.limit();
        }
        String scope=periods.getFirst().label()+filterLabel(query)+" · "+switch(group) {
            case MONTH -> results.size()+" 个自然月";
            case ANNUAL_PEAK -> "各年分别比较月份";
            case YEAR -> "按年";
            case CALENDAR -> "历年同月合并";
            default -> "逐日";
        };
        String title=metricName+(query.op()==Op.HIGH ? "最高" : "最低");
        if (group==Group.DAY) {
            if (metric==Metric.HIGH && query.op()==Op.HIGH) title="最高气温";
            if (metric==Metric.LOW && query.op()==Op.LOW) title="最低气温";
            if (metric==Metric.SPREAD) title=query.op()==Op.HIGH ? "日温差最大" : "日温差最小";
        }
        if (query.limit()>1) title+=" · 前 "+query.limit()+" 名";
        var notes=new ArrayList<String>();
        if (tied) notes.add("含并列");
        if (ranked.size()>12) notes.add("共 "+ranked.size()+" 项，展示前 12 项");
        if (missing>0) notes.add(missing+" 天无有效值");
        var items=ranked.stream().limit(12).map(b->b.entry(metric,group==Group.DAY)).toList();
        return new Summary(title,scope,items,String.join(" · ",notes));
    }

    private static boolean eligible(LocalDate d,StatisticsQuery query) {
        return query.monthFilter()==0 || d.getMonthValue()==query.monthFilter();
    }

    private static String filterLabel(StatisticsQuery query) {
        return query.monthFilter()==0 ? "" : " · 仅统计 "+query.monthFilter()+" 月";
    }

    private static List<Bucket> top(List<Bucket> values,Comparator<Bucket> order,int limit) {
        var sorted=values.stream().sorted(order).toList();
        int n=Math.min(limit,sorted.size());
        while(n<sorted.size() && sorted.get(n-1).compare(sorted.get(n))==0) n++;
        return sorted.subList(0,n);
    }

    private static Bucket bucketFor(Group group,LocalDate date,Span span) {
        return switch(group) {
            case DAY -> new Bucket(date.toString(),date.toString());
            case MONTH, ANNUAL_PEAK -> new Bucket(Span.monthLabel(date), YearMonth.from(date).toString());
            case YEAR -> new Bucket(date.getYear()+"年",String.valueOf(date.getYear()));
            case CALENDAR -> new Bucket(date.getMonthValue()+"月",null);
            case ALL -> new Bucket(span.label(),span.days()==span.from().lengthOfMonth() && span.from().getDayOfMonth()==1
                    ? YearMonth.from(span.from()).toString() : span.days()==span.from().lengthOfYear() && span.from().getDayOfYear()==1
                    ? String.valueOf(span.from().getYear()) : null);
        };
    }

    private static Summary count(StatisticsQuery query,List<Span> periods,List<WeatherDaily> rows) {
        var items=new ArrayList<Entry>();
        var metric=query.metric();
        var threshold=query.threshold();
        for (var span:periods) {
            int valid=0,total=0;
            for (var day:rows) {
                if (!span.contains(day.getObsDate()) || !eligible(day.getObsDate(),query)) continue;
                BigDecimal value=metric.read.apply(day);
                if (value==null) continue;
                valid++;
                if (threshold==null || threshold.matches(value)) total++;
            }
            if (valid==0) throw invalid(span.label()+"的"+metric.label+"缺测或无记录，无法统计。");
            long days=span.from().datesUntil(span.to().plusDays(1)).filter(d->eligible(d,query)).count();
            items.add(new Entry(span.label(),total+" 天",valid+"/"+days+" 天",null,null));
        }
        if (threshold==null) return new Summary("观测天数","香港总站"+filterLabel(query),items,"");
        return new Summary(metric.label+" "+threshold.sign()+" "+threshold.number().toPlainString()+" "+metric.unit,
                "符合条件的天数"+filterLabel(query),List.copyOf(items),"");
    }
}
