package com.example.hkoweather.mapper;

import com.example.hkoweather.domain.WeatherDaily;
import com.example.hkoweather.dto.WeatherRecordResponse;
import com.example.hkoweather.dto.WeatherRecordDetailResponse;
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
            SELECT id, obs_date, maxt_c, temp_c, mint_c, rh_pct, mslp_hpa, missing_fields
              FROM weather_daily
             WHERE station_code = #{stationCode}
               AND obs_date BETWEEN #{from} AND #{to}
             ORDER BY obs_date
            """)
    List<WeatherDaily> selectRange(@Param("stationCode") String stationCode,
                                   @Param("from") LocalDate from,
                                   @Param("to") LocalDate to);

    /** 分页查询：日期关键词走区间，文本关键词走站点代码/名称模糊匹配。 */
    @Select("""
            <script>
            SELECT w.id, station_code, station_name, obs_date, maxt_c, temp_c, mint_c, rh_pct,
                   mslp_hpa, missing_fields, (f.id IS NOT NULL) AS favorited
              FROM weather_daily w LEFT JOIN favorite f ON f.record_id = w.id
             WHERE 1 = 1
            <if test="dateFrom != null"> AND obs_date &gt;= #{dateFrom} </if>
            <if test="dateTo != null"> AND obs_date &lt;= #{dateTo} </if>
            <if test="keywordLike != null">
               AND (station_name LIKE CONCAT('%', #{keywordLike}, '%') ESCAPE '!'
                    OR station_code LIKE CONCAT('%', #{keywordLike}, '%') ESCAPE '!')
            </if>
            <choose>
                <when test="sort == 'date_asc'"> ORDER BY obs_date ASC, w.id ASC </when>
                <otherwise> ORDER BY obs_date DESC, w.id DESC </otherwise>
            </choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<WeatherRecordResponse> selectPage(@Param("dateFrom") LocalDate dateFrom,
                                  @Param("dateTo") LocalDate dateTo,
                                  @Param("keywordLike") String keywordLike,
                                  @Param("sort") String sort,
                                  @Param("limit") int limit,
                                  @Param("offset") long offset);

    /** 与 selectPage 完全相同的条件，保证 total 与 list 口径一致。 */
    @Select("""
            <script>
            SELECT COUNT(*)
              FROM weather_daily
             WHERE 1 = 1
            <if test="dateFrom != null"> AND obs_date &gt;= #{dateFrom} </if>
            <if test="dateTo != null"> AND obs_date &lt;= #{dateTo} </if>
            <if test="keywordLike != null">
               AND (station_name LIKE CONCAT('%', #{keywordLike}, '%') ESCAPE '!'
                    OR station_code LIKE CONCAT('%', #{keywordLike}, '%') ESCAPE '!')
            </if>
            </script>
            """)
    long countPage(@Param("dateFrom") LocalDate dateFrom,
                   @Param("dateTo") LocalDate dateTo,
                   @Param("keywordLike") String keywordLike);

    @Select("""
            SELECT w.id, w.station_code, w.station_name, w.obs_date, w.maxt_c, w.temp_c, w.mint_c,
                   w.rh_pct, w.mslp_hpa, w.missing_fields, w.source_url, w.collect_log_id,
                   w.created_at, w.updated_at, (f.id IS NOT NULL) AS favorited, l.batch_no, l.finished_at
              FROM weather_daily w LEFT JOIN favorite f ON f.record_id = w.id
              LEFT JOIN collect_log l ON l.id = w.collect_log_id
             WHERE w.id = #{id}
            """)
    WeatherRecordDetailResponse selectById(@Param("id") long id);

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
