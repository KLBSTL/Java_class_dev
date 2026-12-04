package com.example.hkoweather.mapper;

import com.example.hkoweather.domain.Favorite;
import com.example.hkoweather.dto.FavoriteListItem;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface FavoriteMapper {

    @Insert("INSERT INTO favorite (record_id, note) SELECT id, #{note} FROM weather_daily WHERE id = #{recordId}")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Favorite favorite);

    @Update("UPDATE favorite SET note = #{note} WHERE id = #{id}")
    int updateNote(@Param("id") long id, @Param("note") String note);

    @Delete("DELETE FROM favorite WHERE id = #{id}")
    int deleteById(@Param("id") long id);

    String FIELDS = """
            SELECT f.id, f.record_id, f.note, f.created_at, f.updated_at, w.obs_date,
                   w.maxt_c, w.temp_c, w.mint_c, w.rh_pct, w.mslp_hpa, w.missing_fields
            """;
    String JOIN_WEATHER = """
              FROM favorite f
              JOIN weather_daily w ON w.id = f.record_id
            """;
    String FILTERS = """
             WHERE 1 = 1
            <if test="keyword != null and keyword != ''">
               AND (DATE_FORMAT(w.obs_date, '%Y-%m-%d') LIKE CONCAT(#{keyword}, '%') ESCAPE '!'
                    OR f.note LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!')
            </if>
            <if test="recordId != null">
               AND f.record_id = #{recordId}
            </if>
            """;
    @Select("<script>" + FIELDS + JOIN_WEATHER + FILTERS + """
             ORDER BY f.created_at DESC, f.id DESC
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<FavoriteListItem> selectPage(@Param("keyword") String keyword,
                                      @Param("recordId") Long recordId,
                                      @Param("offset") long offset,
                                      @Param("size") int size);

    @Select("<script>SELECT COUNT(*) " + JOIN_WEATHER + FILTERS + "</script>")
    long count(@Param("keyword") String keyword, @Param("recordId") Long recordId);

    @Select(FIELDS + JOIN_WEATHER + "WHERE f.id = #{id}")
    FavoriteListItem selectItemById(@Param("id") long id);
}
