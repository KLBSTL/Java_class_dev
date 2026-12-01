package com.example.hkoweather.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 仅用于连通性自检，不做业务查询。
 */
@Mapper
public interface HealthMapper {

    @Select("SELECT 1")
    Integer ping();

    @Select("SELECT VERSION()")
    String databaseVersion();

    @Select("SELECT COUNT(*) FROM weather_daily")
    long countWeatherDaily();

    @Select("SELECT COUNT(*) FROM collect_log")
    long countCollectLog();

    @Select("SELECT COUNT(*) FROM favorite")
    long countFavorite();
}
