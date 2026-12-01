package com.example.hkoweather.mapper;

import com.example.hkoweather.domain.WeatherDaily;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface WeatherDailyMapper {

    /** 读取指定站点在日期区间内已有的行，用于分类新增/更新/未变化。 */
    @Select("""
            SELECT obs_date, maxt_c, temp_c, mint_c, rh_pct, mslp_hpa, missing_fields
              FROM weather_daily
             WHERE station_code = #{stationCode}
               AND obs_date BETWEEN #{from} AND #{to}
            """)
    List<WeatherDaily> selectRange(@Param("stationCode") String stationCode,
                                   @Param("from") LocalDate from,
                                   @Param("to") LocalDate to);

    /**
     * 分片多值 upsert，依赖 uk_station_date(station_code, obs_date) 保证幂等。
     * 行别名语法 AS new 需要 MySQL >= 8.0.19（本机 8.0.40 满足）。
     */
    @Insert("""
            <script>
            INSERT INTO weather_daily
                (station_code, station_name, obs_date, maxt_c, temp_c, mint_c, rh_pct, mslp_hpa,
                 missing_fields, source_url, collect_log_id)
            VALUES
            <foreach collection="rows" item="row" separator=",">
                (#{row.stationCode}, #{row.stationName}, #{row.obsDate}, #{row.maxtC},
                 #{row.tempC}, #{row.mintC}, #{row.rhPct}, #{row.mslpHpa},
                 #{row.missingFields}, #{row.sourceUrl}, #{row.collectLogId})
            </foreach>
            AS new
            ON DUPLICATE KEY UPDATE
                station_name   = new.station_name,
                maxt_c         = new.maxt_c,
                temp_c         = new.temp_c,
                mint_c         = new.mint_c,
                rh_pct         = new.rh_pct,
                mslp_hpa       = new.mslp_hpa,
                missing_fields = new.missing_fields,
                source_url     = new.source_url,
                collect_log_id = new.collect_log_id
            </script>
            """)
    int upsertBatch(@Param("rows") List<WeatherDaily> rows);
}
