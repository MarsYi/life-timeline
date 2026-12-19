from __future__ import annotations

import json
from datetime import date

import httpx
from fastapi import HTTPException
from sqlalchemy import delete
from sqlalchemy.orm import Session as OrmSession

from ..models import Holiday, HolidaySyncLog
from ..seed import set_setting
from ..timeutil import now_local, today_local

URLS = [
    "https://raw.githubusercontent.com/NateScarlet/holiday-cn/master/{year}.json",
    "https://cdn.jsdelivr.net/gh/NateScarlet/holiday-cn@master/{year}.json",
]


def _log(db: OrmSession, year: int, status: str, message: str) -> None:
    db.add(HolidaySyncLog(year=year, status=status, message=message[:1000], fetched_at=now_local()))


def _parse_days_obj(obj) -> dict[int, list[dict]]:
    """把 holiday-cn JSON（单年对象或对象数组）按年份分组。"""
    objects = obj if isinstance(obj, list) else [obj]
    grouped: dict[int, list[dict]] = {}
    for item in objects:
        if not isinstance(item, dict) or not isinstance(item.get("days"), list):
            raise ValueError("JSON 格式不正确：需要包含 days 数组")
        for d in item["days"]:
            if not isinstance(d, dict) or "date" not in d or "name" not in d or "isOffDay" not in d:
                raise ValueError("days 中存在缺少 date/name/isOffDay 的条目")
            dt = date.fromisoformat(str(d["date"]))
            grouped.setdefault(dt.year, []).append(
                {"date": dt, "name": str(d["name"])[:100], "is_off_day": bool(d["isOffDay"])}
            )
    return grouped


def _replace_year(db: OrmSession, year: int, days: list[dict]) -> int:
    db.execute(delete(Holiday).where(Holiday.year == year))
    for d in days:
        db.add(Holiday(date=d["date"], name=d["name"], is_off_day=d["is_off_day"], year=year))
    return len(days)


def fetch_year(year: int) -> list[dict] | None:
    last_error: Exception | None = None
    for template in URLS:
        url = template.format(year=year)
        try:
            resp = httpx.get(url, timeout=15.0, follow_redirects=True)
            if resp.status_code == 404:
                return None
            resp.raise_for_status()
            data = resp.json()
            grouped = _parse_days_obj(data)
            return grouped.get(year, [])
        except Exception as exc:  # noqa: BLE001
            last_error = exc
            continue
    raise RuntimeError(f"拉取 {year} 年节假日失败: {last_error}")


def sync_holidays(db: OrmSession, years: list[int] | None = None) -> list[dict]:
    if years is None:
        y = today_local().year
        years = [y, y + 1]
    results: list[dict] = []
    for year in years:
        try:
            days = fetch_year(year)
            if days is None:
                _log(db, year, "skipped", "该年度数据尚未发布（404）")
                results.append({"year": year, "status": "skipped", "count": 0, "message": "该年度数据尚未发布"})
            else:
                count = _replace_year(db, year, days)
                _log(db, year, "success", f"写入 {count} 天")
                results.append({"year": year, "status": "success", "count": count, "message": "同步成功"})
        except Exception as exc:  # noqa: BLE001
            db.rollback()
            _log(db, year, "failed", str(exc))
            results.append({"year": year, "status": "failed", "count": 0, "message": str(exc)})
        db.commit()
    set_setting(db, "holiday_last_sync", now_local().isoformat(timespec="seconds"))
    db.commit()
    return results


def import_holidays_json(db: OrmSession, raw: str) -> list[dict]:
    raw = (raw or "").strip()
    if not raw:
        raise HTTPException(status_code=422, detail="请粘贴 holiday-cn 的 JSON")
    try:
        obj = json.loads(raw)
        grouped = _parse_days_obj(obj)
    except HTTPException:
        raise
    except Exception as exc:  # noqa: BLE001
        raise HTTPException(status_code=422, detail=f"JSON 解析失败：{exc}") from exc
    if not grouped:
        raise HTTPException(status_code=422, detail="没有可导入的节假日数据")
    results = []
    for year, days in sorted(grouped.items()):
        count = _replace_year(db, year, days)
        _log(db, year, "success", f"手动导入 {count} 天")
        results.append({"year": year, "status": "success", "count": count, "message": "导入成功"})
    db.commit()
    return results
