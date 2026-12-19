"""农历换算：只在服务端使用 lunar_python，对外一律返回公历日期与中文文案。"""
from __future__ import annotations

from datetime import date, timedelta

from lunar_python import Lunar, Solar

_CN_MONTH = ["", "正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊"]
_CN_DAY = [
    "", "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
    "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
    "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十",
]


def lunar_label(month: int, day: int, is_leap: bool = False) -> str:
    if not month or not day:
        return ""
    m = _CN_MONTH[month] if 1 <= month <= 12 else str(month)
    d = _CN_DAY[day] if 1 <= day <= 30 else str(day)
    return f"农历{'闰' if is_leap else ''}{m}月{d}"


def solar_to_lunar(d: date) -> dict:
    lunar = Solar.fromYmd(d.year, d.month, d.day).getLunar()
    m = lunar.getMonth()
    return {
        "year": lunar.getYear(),
        "month": abs(m),
        "day": lunar.getDay(),
        "is_leap": m < 0,
        "label": lunar_label(abs(m), lunar.getDay(), m < 0),
    }


def _lunar_day_candidates(day: int) -> list[int]:
    return [day, 29] if day == 30 else [day]


def lunar_to_solar(lunar_year: int, month: int, day: int, is_leap: bool = False) -> date | None:
    """农历年月日 -> 公历日期。

    闰月不存在时回退到同月非闰月；三十不存在时回退到廿九。
    """
    month_signs = [-month, month] if is_leap else [month]
    for sign in month_signs:
        for d in _lunar_day_candidates(day):
            try:
                lunar = Lunar.fromYmd(lunar_year, sign, d)
                if lunar.getMonth() != sign or lunar.getDay() != d:
                    continue
                solar = lunar.getSolar()
                return date(solar.getYear(), solar.getMonth(), solar.getDay())
            except Exception:
                continue
    return None


def next_lunar_occurrence(month: int, day: int, is_leap: bool, on_or_after: date) -> date:
    """不早于 on_or_after 的下一次农历月日对应公历日期。"""
    lunar_year = Solar.fromYmd(on_or_after.year, on_or_after.month, on_or_after.day).getLunar().getYear()
    for y in range(lunar_year, lunar_year + 12):
        cand = lunar_to_solar(y, month, day, is_leap)
        if cand and cand >= on_or_after:
            return cand
    raise ValueError(f"无法换算农历 {month} 月 {day} 日")


def lunar_occurrences_between(month: int, day: int, is_leap: bool, start: date, end: date) -> list[date]:
    out: list[date] = []
    ly_start = Solar.fromYmd(start.year, start.month, start.day).getLunar().getYear()
    ly_end = Solar.fromYmd(end.year, end.month, end.day).getLunar().getYear()
    for y in range(ly_start - 1, ly_end + 2):
        cand = lunar_to_solar(y, month, day, is_leap)
        if cand and start <= cand <= end:
            out.append(cand)
    return sorted(set(out))
