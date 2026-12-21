"""重复规则与日期派生。

规则：
- repeat_unit == none：一次性，完成后归档。
- calendar_type == lunar：仅支持 fixed_schedule + 每年（农历生日）。
- fixed_schedule：保持原日历节奏；完成后推进到严格晚于 max(本周期到期日, 完成日) 的下一个计划日。
- after_completion：从完成日重新起算 N 天/月/年。
"""
from __future__ import annotations

import calendar
from datetime import date, timedelta

from .lunar import lunar_occurrences_between, next_lunar_occurrence

VALID_UNITS = {"none", "day", "month", "year"}
VALID_MODES = {"fixed_schedule", "after_completion"}


def clamp_date(year: int, month: int, day: int) -> date:
    return date(year, month, min(day, calendar.monthrange(year, month)[1]))


def add_months(base: date, months: int, anchor_day: int | None = None) -> date:
    total = base.month - 1 + months
    y = base.year + total // 12
    m = total % 12 + 1
    return clamp_date(y, m, anchor_day or base.day)


def add_years(base: date, years: int, anchor_month: int | None = None, anchor_day: int | None = None) -> date:
    return clamp_date(base.year + years, anchor_month or base.month, anchor_day or base.day)


def add_units(base: date, n: int, unit: str, anchor_month: int | None = None, anchor_day: int | None = None) -> date:
    if unit == "day":
        return base + timedelta(days=n)
    if unit == "month":
        return add_months(base, n, anchor_day)
    if unit == "year":
        return add_years(base, n, anchor_month, anchor_day)
    raise ValueError(f"unsupported repeat unit: {unit}")


def next_annual_occurrence(
    due: date,
    today: date,
    interval: int = 1,
    anchor_month: int | None = None,
    anchor_day: int | None = None,
) -> date:
    """年度固定日程（纪念日/生日）滚动到不早于 today 的下一个周年日。"""
    if due >= today:
        return due
    am = anchor_month or due.month
    ad = anchor_day or due.day
    step = max(1, int(interval or 1))
    k = 1
    while k < 500:
        cand = add_years(due, step * k, am, ad)
        if cand >= today:
            return cand
        k += 1
    return due


def next_fixed_due(
    event,
    from_due: date,
    done_on: date,
) -> date:
    """fixed_schedule 完成后推进到下一个计划日。"""
    target = max(from_due, done_on) + timedelta(days=1)
    unit = event.repeat_unit
    interval = max(1, event.repeat_interval or 1)
    if event.calendar_type == "lunar" and unit == "year":
        return next_lunar_occurrence(event.lunar_month, event.lunar_day, bool(event.lunar_is_leap), target)
    if unit == "day":
        step = interval
        gap = (target - from_due).days
        k = max(1, (gap + step - 1) // step)
        return from_due + timedelta(days=step * k)
    if unit == "month":
        anchor_day = event.anchor_day or from_due.day
        k = 1
        while k < 6000:
            cand = add_months(from_due, interval * k, anchor_day)
            if cand >= target:
                return cand
            k += 1
        raise ValueError("无法计算下一次月周期")
    if unit == "year":
        am = event.anchor_month or from_due.month
        ad = event.anchor_day or from_due.day
        k = 1
        while k < 500:
            cand = add_years(from_due, interval * k, am, ad)
            if cand >= target:
                return cand
            k += 1
        raise ValueError("无法计算下一次年周期")
    raise ValueError(f"unsupported repeat unit: {unit}")


def next_after_completion(done_on: date, event) -> date:
    unit = event.repeat_unit
    if unit == "none":
        return done_on
    interval = max(1, event.repeat_interval or 1)
    return add_units(done_on, interval, unit, done_on.month, done_on.day)


def advance_after_complete(event, from_due: date, done_on: date) -> date | None:
    """返回下一个到期日；一次性事件返回 None（归档）。"""
    if event.repeat_unit == "none":
        return None
    if event.repeat_mode == "after_completion":
        return next_after_completion(done_on, event)
    return next_fixed_due(event, from_due, done_on)


def occurrences_between(event, start: date, end: date, today: date | None = None) -> list[tuple[date, bool]]:
    """返回区间内的 (日期, 是否下一次真实发生日)。

    周期事件在未完成前，未来周期只是按节奏的投影（is_real=False）。
    """
    if start > end:
        return []
    nxt = event.next_due_date
    if event.archived or event.repeat_unit == "none":
        return [(nxt, True)] if start <= nxt <= end else []
    unit = event.repeat_unit
    interval = max(1, event.repeat_interval or 1)
    mode = event.repeat_mode
    if (
        today is not None
        and event.calendar_type != "lunar"
        and unit == "year"
        and mode == "fixed_schedule"
    ):
        nxt = next_annual_occurrence(nxt, today, interval, event.anchor_month, event.anchor_day)
    if mode == "fixed_schedule":
        if event.calendar_type == "lunar" and unit == "year":
            return [(d, d == nxt) for d in lunar_occurrences_between(event.lunar_month, event.lunar_day, bool(event.lunar_is_leap), start, end)]
        if unit == "year":
            am = event.anchor_month or nxt.month
            ad = event.anchor_day or nxt.day
            out: list[tuple[date, bool]] = []
            for y in range(start.year - 1, end.year + 2):
                cand = clamp_date(y, am, ad)
                if start <= cand <= end:
                    out.append((cand, cand == nxt))
            return sorted(set(out), key=lambda x: x[0])
        if unit == "month":
            anchor_day = event.anchor_day or nxt.day
            out = []
            k = 0
            while k < 6000:
                cand = add_months(nxt, interval * k, anchor_day)
                if cand > end:
                    break
                if cand >= start:
                    out.append((cand, k == 0))
                k += 1
            return out
        if unit == "day":
            out = []
            k = 0
            if nxt < start:
                k = (start - nxt).days // interval
            while k < 100000:
                cand = nxt + timedelta(days=interval * k)
                if cand > end:
                    break
                if cand >= start:
                    out.append((cand, k == 0))
                k += 1
            return out
    # after_completion: 未来周期取决于实际完成日，只展示下一次
    return [(nxt, True)] if start <= nxt <= end else []
