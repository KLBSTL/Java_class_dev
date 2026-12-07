-- =====================================================================
-- 02_create_user.sql  创建应用专用账号（最小权限）
-- 执行：mysql -u root -p < sql/02_create_user.sql
-- 首次创建时 MySQL 在执行结果中显示随机密码，请用私密客户端接收并保存。
-- =====================================================================

CREATE USER IF NOT EXISTS 'hko_app'@'127.0.0.1' IDENTIFIED BY RANDOM PASSWORD;

-- 仅授予业务表 DML 权限；建表/改表由管理员账号执行 01_schema.sql
GRANT SELECT, INSERT, UPDATE, DELETE ON hko_weather.* TO 'hko_app'@'127.0.0.1';

-- 查看授权结果
SHOW GRANTS FOR 'hko_app'@'127.0.0.1';
