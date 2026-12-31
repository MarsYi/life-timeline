"""事件规则投影：状态、到期窗口、摘要分桶与重复文案的唯一实现。"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import date

from fastapi import HTTPException

from .lunar import next_lunar_occurrence
from .recurrence import VALID_MODES, VALID_UNITS, next_annual_occurrence


@dataclass(frozen=True)
class DueProjection:
    status: str
    days_until: int | None
    bucket: str | None


def classify_due(
    next_due_date: date, *, archived: bool, lead_days: int, today: date
) -> DueProjection:
    if archived:
        return DueProjection("completed", None, None)
    days = (next_due_date - today).days
    if days < 0:
        return DueProjection("overdue", days, "overdue")
    if days == 0:
        return DueProjection("today", 0, "today")
    if days <= max(0, int(lead_days or 0)):
        return DueProjection("upcoming", days, "upcoming")
    return DueProjection("later", days, None)


def effective_due_date(event, today: date) -> date:
    """事件下一次实际提醒日期：年度固定日期（纪念日/生日）自动滚动到下一个周年日。"""
    due = event.next_due_date
    if event.archived or event.calendar_type == "lunar":
        return due
    if event.repeat_unit != "year" or event.repeat_mode != "fixed_schedule":
        return due
    return next_annual_occurrence(
        due,
        today,
        event.repeat_interval or 1,
        event.anchor_month,
        event.anchor_day,
    )


def project_event(event, today: date) -> DueProjection:
    if getattr(event, "mode", "reminder") == "record":
        return DueProjection("recorded", None, None)
    return classify_due(
        effective_due_date(event, today),
        archived=bool(event.archived),
        lead_days=event.lead_days,
        today=today,
    )


def repeat_label(calendar_type: str, repeat_unit: str, repeat_interval: int, repeat_mode: str) -> str:
    if repeat_unit == "none":
        return "不重复"
    interval = max(1, int(repeat_interval or 1))
    if repeat_unit == "day":
        base = "每天" if interval == 1 else f"每 {interval} 天"
    elif repeat_unit == "month":
        base = "每月" if interval == 1 else f"每 {interval} 个月"
    elif repeat_unit == "year":
        base = "每年" if interval == 1 else f"每 {interval} 年"
    else:
        base = f"每 {interval} {repeat_unit}"
    if calendar_type == "lunar":
        return f"{base}农历"
    if repeat_mode == "after_completion":
        return f"{base}（完成后推进）"
    return f"{base}（固定日期）"


def normalize_schedule(values: dict, *, today: date) -> dict:
    cal = values.get("calendar_type", "solar")
    unit = values.get("repeat_unit", "none")
    mode = values.get("repeat_mode", "fixed_schedule")
    interval = values.get("repeat_interval", 1) or 1
    if unit not in VALID_UNITS:
        raise HTTPException(status_code=422, detail="重复单位不合法")
    if mode not in VALID_MODES:
        raise HTTPException(status_code=422, detail="重复方式不合法")
    if cal == "lunar":
        if not values.get("lunar_month") or not values.get("lunar_day"):
            raise HTTPException(status_code=422, detail="农历事件需要填写农历月和日")
        if unit != "year" or mode != "fixed_schedule":
            raise HTTPException(status_code=422, detail="农历事件仅支持每年固定日期重复")
        if interval != 1:
            raise HTTPException(status_code=422, detail="农历事件暂只支持每年一次")
        values["repeat_unit"] = "year"
        values["repeat_interval"] = 1
        values["repeat_mode"] = "fixed_schedule"
        values["next_due_date"] = next_lunar_occurrence(
            int(values["lunar_month"]), int(values["lunar_day"]), bool(values.get("lunar_is_leap")), today
        )
        values["anchor_month"] = None
        values["anchor_day"] = None
        return values
    if not values.get("next_due_date"):
        raise HTTPException(status_code=422, detail="需要填写到期日期")
    if unit == "none":
        values["repeat_unit"] = "none"
        values["repeat_interval"] = 1
        values["repeat_mode"] = "fixed_schedule"
    due: date = values["next_due_date"]
    values["anchor_month"] = due.month
    values["anchor_day"] = due.day
    values["lunar_month"] = None
    values["lunar_day"] = None
    values["lunar_is_leap"] = False
    return values
