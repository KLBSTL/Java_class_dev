-- =====================================================================
-- 01_schema.sql  香港每日天气查询与收藏系统 · 建库与三表
-- 目标库：MySQL 8.0.40
-- 执行：mysql -u root -p < sql/01_schema.sql
-- 警告：脚本会先删除同名表，仅用于课程环境初始化，切勿在生产库执行
-- =====================================================================

CREATE DATABASE IF NOT EXISTS hko_weather
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE hko_weather;

DROP TABLE IF EXISTS favorite;
DROP TABLE IF EXISTS weather_daily;
DROP TABLE IF EXISTS collect_log;

-- 表 1/3：采集批次日志（一次手动采集一行）
CREATE TABLE collect_log
(
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    batch_no       VARCHAR(32)     NOT NULL COMMENT '批次号，如 20260315-153012-a1b2',
    trigger_type   VARCHAR(16)     NOT NULL DEFAULT 'MANUAL' COMMENT '触发方式：MANUAL',
    started_at     DATETIME        NOT NULL COMMENT '开始时间',
    finished_at    DATETIME        NULL COMMENT '结束时间',
    status         VARCHAR(16)     NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/SUCCESS/PARTIAL/FAILED',
    total_files    TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '计划文件数（应为 5）',
    success_files  TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '成功文件数',
    fetched_rows   INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '解析到的原始行数',
    inserted_rows  INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '新增记录数',
    updated_rows   INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '更新记录数',
    skipped_rows   INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '去重/非总站跳过数',
    failed_rows    INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '解析失败行数',
    message        VARCHAR(500)    NULL COMMENT '失败原因摘要',
    duration_ms    INT UNSIGNED    NULL COMMENT '耗时（毫秒）',
    created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    updated_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_batch_no (batch_no),
    KEY idx_started_at (started_at),
    KEY idx_status (status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT = '采集批次日志';

-- 表 2/3：每日天气记录（一行 = 站点 + 日期）
CREATE TABLE weather_daily
(
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    station_code    VARCHAR(16)     NOT NULL DEFAULT 'HKO' COMMENT '站点代码',
    station_name    VARCHAR(64)     NOT NULL DEFAULT '香港天文台总部' COMMENT '站点名称',
    obs_date        DATE            NOT NULL COMMENT '观测日期（香港时间）',
    maxt_c          DECIMAL(4, 1)   NULL COMMENT '日最高气温 ℃',
    temp_c          DECIMAL(4, 1)   NULL COMMENT '日平均气温 ℃',
    mint_c          DECIMAL(4, 1)   NULL COMMENT '日最低气温 ℃',
    rh_pct          DECIMAL(4, 1)   NULL COMMENT '日平均相对湿度 %',
    mslp_hpa        DECIMAL(6, 2)   NULL COMMENT '日平均气压 hPa',
    missing_fields  VARCHAR(64)     NULL COMMENT '缺失变量，分号分隔，如 maxt;mslp',
    source_url      VARCHAR(255)    NULL COMMENT '来源数据集页面',
    collect_log_id  BIGINT UNSIGNED NULL COMMENT '产出批次',
    created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    updated_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_station_date (station_code, obs_date),
    KEY idx_obs_date (obs_date),
    KEY idx_collect_log (collect_log_id),
    CONSTRAINT fk_weather_collect_log FOREIGN KEY (collect_log_id)
        REFERENCES collect_log (id) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT = '每日天气记录';

-- 表 3/3：收藏与备注（有行即已收藏；一条记录最多一条收藏）
CREATE TABLE favorite
(
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    record_id   BIGINT UNSIGNED NOT NULL COMMENT '天气记录主键',
    note        VARCHAR(255)    NULL COMMENT '用户备注',
    created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '收藏时间',
    updated_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_record_id (record_id),
    CONSTRAINT fk_favorite_record FOREIGN KEY (record_id)
        REFERENCES weather_daily (id) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT = '收藏与备注';

-- 自检：三表存在且可查询
SELECT table_name, table_rows
FROM information_schema.tables
WHERE table_schema = 'hko_weather'
ORDER BY table_name;
