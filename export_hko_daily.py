#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""导出香港天文台总站每日五项观测，按日期合并为单表 CSV（默认 2020–2024）。

数据源（官方，公开免费、免登录、无验证码）：
    https://data.weather.gov.hk/weatherAPI/hko_data/csdi/dataset/daily_HKO_<CODE>_ALL.csv
    CODE = MAXT（日最高气温）/ TEMP（日平均气温）/ MINT（日最低气温）
           / RH（日平均相对湿度）/ MSLP（日平均气压）

课程采集约束：
    * 仅用 Python 标准库；
    * 手动触发、串行下载，两次请求间隔 >= 1 秒；
    * 单次请求超时 + 有限次重试（指数退避 + 抖动）；
    * 清洗缺测标记/越界值、按「站点+日期」去重、保留缓存与运行日志；
    * 不连接数据库，只输出 CSV。
"""

from __future__ import annotations

import argparse
import csv
import datetime as dt
import io
import logging
import os
import random
import re
import sys
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path
from typing import Dict, List, Optional, Tuple

BASE_URL = (
    "https://data.weather.gov.hk/weatherAPI/hko_data/csdi/dataset/"
    "daily_HKO_{code}_ALL.csv"
)
# 建议改成自己的联系方式，便于来源识别（不填也不影响运行）
USER_AGENT = "HKO-Coursework-Exporter/1.0 (student project; contact: you@example.edu)"

DEFAULT_START_YEAR = 2020
DEFAULT_END_YEAR = 2024
MIN_INTERVAL_SEC = 1.0      # 课程要求：>= 1 秒
DEFAULT_TIMEOUT_SEC = 30.0
DEFAULT_MAX_RETRIES = 3

# 视为缺测的原始标记（小写比较）
MISSING_TOKENS = {
    "", "-", "--", "***", "n/a", "na", "null", "none",
    "trace", "m", "##", "//",
}
NUMBER_RE = re.compile(r"^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$")
LEADING_NUMBER_RE = re.compile(r"^[+-]?(?:\d+(?:\.\d*)?|\.\d+)")


@dataclass(frozen=True)
class FieldSpec:
    """一个观测变量：文件代码 → 输出列名 + 合理值域（清洗用）。"""

    key: str          # 用于拼文件名，如 maxt
    column: str       # 输出 CSV 列名
    label: str        # 中文说明
    low: float        # 合理下限
    high: float       # 合理上限

    @property
    def url(self) -> str:
        return BASE_URL.format(code=self.key.upper())

    @property
    def filename(self) -> str:
        return f"daily_HKO_{self.key.upper()}_ALL.csv"


FIELD_SPECS: Tuple[FieldSpec, ...] = (
    FieldSpec("maxt", "maxt_c", "日最高气温(℃)", -5.0, 45.0),
    FieldSpec("temp", "temp_c", "日平均气温(℃)", -10.0, 45.0),
    FieldSpec("mint", "mint_c", "日最低气温(℃)", -10.0, 40.0),
    FieldSpec("rh", "rh_pct", "日平均相对湿度(%)", 0.0, 100.0),
    FieldSpec("mslp", "mslp_hpa", "日平均气压(hPa)", 950.0, 1050.0),
)


@dataclass
class ParseStats:
    """单个数据集的解析统计，用于日志与问题定位。"""

    rows_read: int = 0
    rows_used: int = 0
    non_hko: int = 0
    bad_date: int = 0
    out_of_range: int = 0
    duplicate: int = 0
    flagged: int = 0
    notes: List[str] = field(default_factory=list)


# --------------------------------------------------------------------------- #
# 日志与限速
# --------------------------------------------------------------------------- #
def setup_logging(log_path: Path) -> logging.Logger:
    logger = logging.getLogger("hko_export")
    logger.setLevel(logging.INFO)
    logger.handlers.clear()
    fmt = logging.Formatter("%(asctime)s %(levelname)s %(message)s", "%Y-%m-%d %H:%M:%S")

    stream = logging.StreamHandler(sys.stdout)
    stream.setFormatter(fmt)
    logger.addHandler(stream)

    log_path.parent.mkdir(parents=True, exist_ok=True)
    file_handler = logging.FileHandler(log_path, encoding="utf-8")
    file_handler.setFormatter(fmt)
    logger.addHandler(file_handler)
    return logger


class RateLimiter:
    """保证任意两次真实网络请求之间至少间隔 interval 秒。"""

    def __init__(self, interval: float) -> None:
        self._interval = max(0.0, interval)
        self._last: Optional[float] = None

    def wait(self) -> None:
        if self._last is not None and self._interval > 0:
            remain = self._interval - (time.monotonic() - self._last)
            if remain > 0:
                time.sleep(remain)
        self._last = time.monotonic()


# --------------------------------------------------------------------------- #
# 下载（带缓存、超时、有限重试）
# --------------------------------------------------------------------------- #
def download_csv(
    spec: FieldSpec,
    cache_dir: Path,
    timeout: float,
    retries: int,
    limiter: RateLimiter,
    logger: logging.Logger,
    refresh: bool = False,
) -> Path:
    dest = cache_dir / spec.filename
    if dest.is_file() and dest.stat().st_size > 0 and not refresh:
        logger.info("缓存命中：%s（%d 字节），跳过下载", dest.name, dest.stat().st_size)
        return dest

    last_error: Optional[BaseException] = None
    for attempt in range(1, retries + 1):
        limiter.wait()
        logger.info("请求 %s（第 %d/%d 次）", spec.url, attempt, retries)
        try:
            request = urllib.request.Request(
                spec.url,
                headers={"User-Agent": USER_AGENT, "Accept": "text/csv,application/csv,*/*"},
            )
            with urllib.request.urlopen(request, timeout=timeout) as response:
                status = getattr(response, "status", 200)
                payload = response.read()
            if status != 200:
                raise RuntimeError(f"HTTP {status}")
            if not payload:
                raise RuntimeError("响应为空")

            tmp = dest.with_name(dest.name + ".part")
            tmp.write_bytes(payload)
            os.replace(tmp, dest)      # 原子落盘，避免半截文件被当缓存
            logger.info("已保存 %s（%d 字节）", dest.name, len(payload))
            return dest
        except (urllib.error.URLError, urllib.error.HTTPError, OSError,
                TimeoutError, ValueError, RuntimeError) as exc:
            last_error = exc
            logger.warning("下载失败：%s", exc)
            if attempt < retries:
                backoff = min(2 ** attempt, 8) + random.uniform(0.0, 0.5)
                logger.info("退避 %.1f 秒后重试", backoff)
                time.sleep(backoff)

    raise RuntimeError(f"下载失败，已重试 {retries} 次：{spec.url}（{last_error}）")


def read_text(path: Path, logger: logging.Logger) -> str:
    raw = path.read_bytes()
    for encoding in ("utf-8-sig", "big5hkscs", "cp1252"):
        try:
            return raw.decode(encoding)
        except UnicodeDecodeError:
            continue
    logger.warning("%s 编码无法确定，按 utf-8 替换非法字节", path.name)
    return raw.decode("utf-8", errors="replace")


# --------------------------------------------------------------------------- #
# 解析与清洗
# --------------------------------------------------------------------------- #
def normalize(name: str) -> str:
    """把表头单元格规范成小写字母数字，兼容中英/多语与空格差异。"""
    return re.sub(r"[^a-z0-9]", "", (name or "").lower())


def detect_header_index(lines: List[str]) -> int:
    """找到同时含 Year / Month / Day / Value 的表头行，跳过说明行。"""
    for index, line in enumerate(lines[:100]):
        if not line.strip():
            continue
        try:
            cells = next(csv.reader(io.StringIO(line)))
        except (csv.Error, StopIteration):
            continue
        names = {normalize(cell) for cell in cells}
        if {"year", "month", "day", "value"} <= names:
            return index
    return -1


def is_hko_station(raw: str) -> bool:
    """仅当文件带站点列时才会调用：只保留天文台总站（HKO）。"""
    text = raw.strip()
    lowered = text.lower()
    return (
        "hko" in lowered
        or "hong kong observatory" in lowered
        or "天文台" in text
    )


def clean_value(raw: Optional[str]) -> Tuple[Optional[float], str]:
    """返回 (数值或 None, 清洗后的原始文本)。"""
    if raw is None:
        return None, ""
    text = raw.replace("\u00a0", " ").strip()
    compact = text.replace(",", "")
    if compact.lower() in MISSING_TOKENS:
        return None, text
    if NUMBER_RE.match(compact):
        return float(compact), text
    match = LEADING_NUMBER_RE.match(compact)   # 兼容 "18.2*" 之类带标记的数值
    if match:
        return float(match.group(0)), text
    return None, text


def parse_dataset(
    text: str,
    spec: FieldSpec,
    logger: logging.Logger,
) -> Tuple[Dict[dt.date, float], ParseStats]:
    stats = ParseStats()
    lines = text.splitlines()
    header_index = detect_header_index(lines)
    if header_index < 0:
        raise ValueError(f"{spec.filename}：未找到含 Year/Month/Day/Value 的表头行")

    reader = csv.DictReader(io.StringIO("\n".join(lines[header_index:])))
    columns: Dict[str, str] = {}
    for raw_name in reader.fieldnames or []:
        columns.setdefault(normalize(raw_name), raw_name or "")

    required = ("year", "month", "day", "value")
    missing_columns = [name for name in required if name not in columns]
    if missing_columns:
        raise ValueError(f"{spec.filename}：表头缺少列 {missing_columns}")

    col_year = columns["year"]
    col_month = columns["month"]
    col_day = columns["day"]
    col_value = columns["value"]
    col_complete = columns.get("datacompleteness")
    col_station = columns.get("station") or columns.get("stationname")

    values: Dict[dt.date, float] = {}
    for row in reader:
        stats.rows_read += 1
        if not any(isinstance(v, str) and v.strip() for v in row.values()):
            continue

        if col_station:
            station = row.get(col_station) or ""
            if not is_hko_station(station):
                stats.non_hko += 1
                continue

        try:
            year = int(float((row.get(col_year) or "").strip()))
            month = int(float((row.get(col_month) or "").strip()))
            day = int(float((row.get(col_day) or "").strip()))
            obs_date = dt.date(year, month, day)
        except (TypeError, ValueError):
            stats.bad_date += 1
            continue

        value, raw_text = clean_value(row.get(col_value))
        if value is not None and not (spec.low <= value <= spec.high):
            stats.out_of_range += 1
            if stats.out_of_range <= 5:
                logger.debug("%s %s 值超出范围被清空：%r", spec.filename, obs_date, raw_text)
            value = None

        if col_complete and value is not None:
            flag = (row.get(col_complete) or "").strip()
            if flag:
                stats.flagged += 1

        if obs_date in values:
            stats.duplicate += 1
            # 同一日期重复出现：保留先出现的有效值，缺测则用后出现的补上
            if values[obs_date] is None and value is not None:
                values[obs_date] = value
                stats.rows_used += 1
            continue

        values[obs_date] = value
        stats.rows_used += 1

    if stats.duplicate:
        logger.warning("%s：发现 %d 条重复日期记录（已按日期去重）",
                       spec.filename, stats.duplicate)
    return values, stats


# --------------------------------------------------------------------------- #
# 合并与输出
# --------------------------------------------------------------------------- #
def iter_days(start: dt.date, end: dt.date):
    current = start
    while current <= end:
        yield current
        current += dt.timedelta(days=1)


def format_value(value: Optional[float]) -> str:
    return "" if value is None else format(value, ".10g")


def build_rows(
    start: dt.date,
    end: dt.date,
    datasets: Dict[str, Dict[dt.date, float]],
) -> List[Dict[str, str]]:
    rows: List[Dict[str, str]] = []
    for obs_date in iter_days(start, end):
        record = {"date": obs_date.isoformat()}
        missing: List[str] = []
        for spec in FIELD_SPECS:
            value = datasets.get(spec.key, {}).get(obs_date)
            record[spec.column] = format_value(value)
            if value is None:
                missing.append(spec.key)
        record["missing_fields"] = ";".join(missing)
        rows.append(record)
    return rows


def write_csv(path: Path, rows: List[Dict[str, str]]) -> None:
    columns = ["date"] + [spec.column for spec in FIELD_SPECS] + ["missing_fields"]
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".part")
    with tmp.open("w", encoding="utf-8-sig", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=columns)
        writer.writeheader()
        writer.writerows(rows)
    os.replace(tmp, path)


def count_values(row: Dict[str, str]) -> int:
    return sum(1 for spec in FIELD_SPECS if row[spec.column] != "")


def report(
    rows: List[Dict[str, str]],
    start: dt.date,
    end: dt.date,
    per_stats: Dict[str, ParseStats],
    failures: List[str],
    out_path: Path,
    logger: logging.Logger,
) -> None:
    total_days = (end - start).days + 1
    complete = sum(1 for row in rows if count_values(row) == len(FIELD_SPECS))
    at_least_one = sum(1 for row in rows if count_values(row) >= 1)
    empty = len(rows) - at_least_one

    logger.info("=" * 68)
    logger.info("输出文件：%s", out_path.resolve())
    logger.info("日期范围：%s ~ %s（日历天数 %d）", start, end, total_days)
    logger.info("合并日历行：%d（每行一个「站点+日期」记录）", len(rows))
    logger.info("五项齐全：%d 行   至少一项有值：%d 行   完全无数据：%d 天",
                complete, at_least_one, empty)
    for spec in FIELD_SPECS:
        covered = sum(1 for row in rows if row[spec.column] != "")
        stats = per_stats.get(spec.key, ParseStats())
        logger.info(
            "  %-5s %-16s 有效 %4d 天 | 读取 %5d 行 采用 %4d 非总站 %d "
            "坏日期 %d 越界 %d 重复 %d",
            spec.key.upper(), spec.label, covered,
            stats.rows_read, stats.rows_used, stats.non_hko,
            stats.bad_date, stats.out_of_range, stats.duplicate,
        )
    logger.info("五项齐全行数 %d（目标 ≥1500：%s）",
                complete, "达标" if complete >= 1500 else "未达标，需按选题预案处理")
    if failures:
        logger.error("有 %d 个数据集未取得目标时段有效观测：%s", len(failures), ", ".join(failures))
    logger.info("=" * 68)


# --------------------------------------------------------------------------- #
# 入口
# --------------------------------------------------------------------------- #
def parse_args(argv: Optional[List[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="导出香港天文台总站每日五项观测并按日期合并为 CSV"
    )
    parser.add_argument("--start-year", type=int, default=DEFAULT_START_YEAR)
    parser.add_argument("--end-year", type=int, default=DEFAULT_END_YEAR)
    parser.add_argument("--out", type=Path, default=None,
                        help="输出 CSV 路径；默认 hko_daily_weather_<起>_<止>.csv")
    parser.add_argument("--cache-dir", type=Path, default=Path("hko_cache"),
                        help="原始文件缓存目录（默认 hko_cache）")
    parser.add_argument("--min-interval", type=float, default=MIN_INTERVAL_SEC,
                        help="两次请求最短间隔秒数，默认 1.0，低于 1.0 会被强制为 1.0")
    parser.add_argument("--timeout", type=float, default=DEFAULT_TIMEOUT_SEC,
                        help="单次请求超时秒数，默认 30")
    parser.add_argument("--retries", type=int, default=DEFAULT_MAX_RETRIES,
                        help="单个数据集最大尝试次数，默认 3")
    parser.add_argument("--refresh", action="store_true", help="忽略缓存重新下载")
    parser.add_argument("--only-with-data", action="store_true",
                        help="只输出至少有一项观测的日期")
    parser.add_argument("--log", type=Path, default=Path("hko_export.log"))
    return parser.parse_args(argv)


def main(argv: Optional[List[str]] = None) -> int:
    args = parse_args(argv)
    logger = setup_logging(args.log)

    try:
        start = dt.date(args.start_year, 1, 1)
        end = dt.date(args.end_year, 12, 31)
    except ValueError as exc:
        logger.error("年份不合法：%s", exc)
        return 2
    if start > end:
        logger.error("起始年份不能晚于结束年份")
        return 2

    if args.min_interval < MIN_INTERVAL_SEC:
        logger.warning("请求间隔 %.2fs 低于课程要求，已强制为 %.1fs",
                       args.min_interval, MIN_INTERVAL_SEC)
        args.min_interval = MIN_INTERVAL_SEC
    args.retries = max(1, args.retries)
    args.timeout = max(1.0, args.timeout)

    out_path = args.out or Path(f"hko_daily_weather_{start.year}_{end.year}.csv")
    args.cache_dir.mkdir(parents=True, exist_ok=True)
    limiter = RateLimiter(args.min_interval)

    logger.info("开始导出：%s ~ %s，共 %d 个官方数据集", start, end, len(FIELD_SPECS))
    logger.info("缓存目录：%s；请求间隔 %.1fs；超时 %.0fs；最多 %d 次尝试",
                args.cache_dir.resolve(), args.min_interval, args.timeout, args.retries)

    datasets: Dict[str, Dict[dt.date, float]] = {}
    per_stats: Dict[str, ParseStats] = {}
    failures: List[str] = []

    for spec in FIELD_SPECS:
        try:
            path = download_csv(spec, args.cache_dir, args.timeout,
                                args.retries, limiter, logger, args.refresh)
            text = read_text(path, logger)
            values, stats = parse_dataset(text, spec, logger)
            datasets[spec.key] = values
            if not any(start <= day <= end and value is not None for day, value in values.items()):
                failures.append(spec.key.upper())
            per_stats[spec.key] = stats
            logger.info("%s 解析完成：可用 %d 天", spec.filename, len(values))
        except Exception as exc:  # noqa: BLE001 —— 单个数据集失败不中断其余
            logger.error("%s 处理失败：%s", spec.filename, exc)
            failures.append(spec.key.upper())
            datasets[spec.key] = {}
            per_stats[spec.key] = ParseStats()

    rows = build_rows(start, end, datasets)
    limited = [row for row in rows if count_values(row) >= 1] if args.only_with_data else rows
    if args.only_with_data:
        logger.info("--only-with-data：%d 行日历记录中有 %d 行含观测值",
                    len(rows), len(limited))

    report(rows, start, end, per_stats, failures, out_path, logger)
    if failures:
        logger.error("取消导出，保留原有文件")
        return 1
    write_csv(out_path, limited)
    logger.info("已写入 %d 行：%s", len(limited), out_path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
