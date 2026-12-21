"""近期日历提醒：周末、二十四节气与节日/放假安排。"""
from __future__ import annotations

from datetime import date, timedelta
from functools import lru_cache

from lunar_python import Lunar, Solar
from sqlalchemy.orm import Session as OrmSession

from ..models import Holiday
from ..timeutil import today_local
from .lunar import lunar_to_solar

WEEKDAY_CN = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]

_TERM_NAMES = set(Lunar.JIE_QI)
_TERM_KEY_ALIASES = {
    "DA_XUE": "大雪",
    "DONG_ZHI": "冬至",
    "XIAO_HAN": "小寒",
    "DA_HAN": "大寒",
    "LI_CHUN": "立春",
    "YU_SHUI": "雨水",
    "JING_ZHE": "惊蛰",
}

# 农历传统节日：名称 -> (农历月, 农历日)
_LUNAR_FESTIVALS = [
    ("腊八节", 12, 8),
    ("除夕", 12, 30),
    ("春节", 1, 1),
    ("元宵节", 1, 15),
    ("龙抬头", 2, 2),
    ("端午节", 5, 5),
    ("七夕节", 7, 7),
    ("中秋节", 8, 15),
    ("重阳节", 9, 9),
]

# 公历固定节日：(名称, 月, 日)
_SOLAR_FESTIVALS = [
    ("元旦", 1, 1),
    ("情人节", 2, 14),
    ("妇女节", 3, 8),
    ("植树节", 3, 12),
    ("劳动节", 5, 1),
    ("青年节", 5, 4),
    ("儿童节", 6, 1),
    ("建党节", 7, 1),
    ("建军节", 8, 1),
    ("教师节", 9, 10),
    ("国庆节", 10, 1),
    ("万圣节", 11, 1),
    ("平安夜", 12, 24),
    ("圣诞节", 12, 25),
]


def _weekday(date_str: str) -> str:
    return WEEKDAY_CN[date.fromisoformat(date_str).weekday()]


def weekend_info(today: date) -> dict:
    wd = today.weekday()
    if wd < 5:
        sat = today + timedelta(days=5 - wd)
        sun = sat + timedelta(days=1)
        return {
            "start_date": sat.isoformat(),
            "end_date": sun.isoformat(),
            "days_until": (sat - today).days,
            "is_weekend": False,
            "weekday": "周六",
        }
    sat = today - timedelta(days=wd - 5)
    sun = sat + timedelta(days=1)
    return {
        "start_date": sat.isoformat(),
        "end_date": sun.isoformat(),
        "days_until": 0,
        "is_weekend": True,
        "weekday": WEEKDAY_CN[wd],
    }


@lru_cache(maxsize=16)
def _solar_terms_for_year(year: int) -> tuple[tuple[date, str], ...]:
    found: dict[date, str] = {}
    for month in (2, 6, 10):
        lunar = Solar.fromYmd(year, month, 15).getLunar()
        for key, solar in lunar.getJieQiTable().items():
            name = _TERM_KEY_ALIASES.get(key, key)
            if name not in _TERM_NAMES:
                continue
            d = date(solar.getYear(), solar.getMonth(), solar.getDay())
            if d.year == year:
                found[d] = name
    return tuple(sorted(found.items()))


def upcoming_solar_terms(today: date, limit: int = 3) -> list[dict]:
    out: list[dict] = []
    for year in (today.year, today.year + 1):
        for d, name in _solar_terms_for_year(year):
            if d < today:
                continue
            out.append(
                {
                    "name": name,
                    "date": d.isoformat(),
                    "days_until": (d - today).days,
                    "weekday": _weekday(d.isoformat()),
                }
            )
            if len(out) >= limit:
                return out
    return out


def _nth_weekday(year: int, month: int, weekday: int, n: int) -> date:
    first = date(year, month, 1)
    offset = (weekday - first.weekday()) % 7
    return first + timedelta(days=offset + (n - 1) * 7)


def _computed_festivals(today: date) -> list[dict]:
    events: list[tuple[date, str]] = []
    # 公历固定节日 + 母亲节/父亲节/感恩节
    for year in (today.year, today.year + 1):
        for name, month, day in _SOLAR_FESTIVALS:
            d = date(year, month, day)
            if d >= today:
                events.append((d, name))
        for name, month, weekday, n in (
            ("母亲节", 5, 6, 2),
            ("父亲节", 6, 6, 3),
            ("感恩节", 11, 3, 4),
        ):
            d = _nth_weekday(year, month, weekday, n)
            if d >= today:
                events.append((d, name))

    lunar_year = Solar.fromYmd(today.year, today.month, today.day).getLunar().getYear()
    for ly in range(lunar_year - 1, lunar_year + 3):
        for name, month, day in _LUNAR_FESTIVALS:
            d = lunar_to_solar(ly, month, day, False)
            if d and d >= today:
                events.append((d, name))
    unique: list[tuple[date, str]] = []
    seen: set[str] = set()
    for d, name in sorted(events):
        if d < today or name in seen:
            continue
        seen.add(name)
        unique.append((d, name))
    return [{"date": d.isoformat(), "name": name} for d, name in unique]


def _holiday_segments(db: OrmSession, today: date, days: int = 240) -> list[dict]:
    end = today + timedelta(days=days)
    rows = (
        db.query(Holiday)
        .filter(Holiday.date >= today, Holiday.date <= end, Holiday.is_off_day.is_(True))
        .order_by(Holiday.date.asc())
        .all()
    )
    segments: list[dict] = []
    for row in rows:
        if segments and (row.date - segments[-1]["end"]).days == 1:
            seg = segments[-1]
            seg["end"] = row.date
            if row.name not in seg["names"]:
                seg["names"].append(row.name)
        else:
            segments.append({"start": row.date, "end": row.date, "names": [row.name]})
    return segments


def _norm_name(name: str) -> str:
    return name.replace("节", "").replace("日", "").strip()


def upcoming_festivals(db: OrmSession, today: date, limit: int = 6) -> list[dict]:
    computed = [dict(item, date=date.fromisoformat(item["date"])) for item in _computed_festivals(today)]
    segments = _holiday_segments(db, today)
    used_segments: set[int] = set()
    matched_segments: dict[int, int] = {}
    # 先按节日名称匹配，避免“除夕”抢占“春节”的放假区间
    for ci, item in enumerate(computed):
        target = _norm_name(item["name"])
        for idx, seg in enumerate(segments):
            if idx in used_segments:
                continue
            if target in {_norm_name(n) for n in seg["names"]}:
                matched_segments[ci] = idx
                used_segments.add(idx)
                break
    for ci, item in enumerate(computed):
        if ci in matched_segments:
            continue
        for idx, seg in enumerate(segments):
            if idx in used_segments:
                continue
            if seg["start"] <= item["date"] <= seg["end"]:
                matched_segments[ci] = idx
                used_segments.add(idx)
                break
    merged: list[dict] = []
    for ci, item in enumerate(computed):
        match_idx = matched_segments.get(ci)
        out = {
            "name": item["name"],
            "date": item["date"].isoformat(),
            "end_date": None,
            "is_holiday": False,
        }
        if match_idx is not None:
            seg = segments[match_idx]
            out["date"] = min(item["date"], seg["start"]).isoformat()
            out["end_date"] = seg["end"].isoformat()
            out["is_holiday"] = True
        merged.append(out)
    for idx, seg in enumerate(segments):
        if idx in used_segments:
            continue
        merged.append(
            {
                "name": "、".join(seg["names"]),
                "date": seg["start"].isoformat(),
                "end_date": seg["end"].isoformat(),
                "is_holiday": True,
            }
        )
    merged.sort(key=lambda x: date.fromisoformat(x["date"]))
    # 同一日期同名只保留一条
    deduped: list[dict] = []
    seen: set[tuple[str, str]] = set()
    for item in merged:
        key = (item["date"], _norm_name(item["name"]))
        if key in seen:
            continue
        seen.add(key)
        d = date.fromisoformat(item["date"])
        if d < today:
            continue
        item["days_until"] = (d - today).days
        item["weekday"] = _weekday(item["date"])
        deduped.append(item)
        if len(deduped) >= limit:
            break
    return deduped


def build_calendar_highlights(db: OrmSession, today: date | None = None) -> dict:
    today = today or today_local()
    return {
        "today": today.isoformat(),
        "weekend": weekend_info(today),
        "solar_terms": upcoming_solar_terms(today),
        "festivals": upcoming_festivals(db, today),
    }
