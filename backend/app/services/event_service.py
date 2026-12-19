from __future__ import annotations

import uuid
from datetime import date, datetime, timedelta

from fastapi import HTTPException
from sqlalchemy.orm import Session as OrmSession

from ..models import (
    Category,
    Event,
    EventAttachment,
    EventLog,
)
from ..schemas import EventCreate, EventUpdate
from ..seed import get_setting
from ..timeutil import now_local, today_local
from .attachment_service import move_event_attachments_to_trash, purge_trash_files
from .changelog import log_change
from .lunar import lunar_label, next_lunar_occurrence
from .recurrence import VALID_MODES, VALID_UNITS, advance_after_complete, occurrences_between


def get_category_or_404(db: OrmSession, category_id: str) -> Category:
    cat = db.get(Category, category_id)
    if not cat:
        raise HTTPException(status_code=422, detail="分类不存在")
    return cat


def _iso(dt: datetime | None) -> str | None:
    return dt.isoformat(timespec="milliseconds") if dt else None


def _normalize_schedule(values: dict, *, today: date, existing: Event | None = None) -> dict:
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
    # solar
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


def create_event(db: OrmSession, payload: EventCreate, today: date | None = None) -> Event:
    today = today or today_local()
    get_category_or_404(db, payload.category_id)
    values = payload.model_dump()
    if values.get("lead_days") is None:
        try:
            values["lead_days"] = int(get_setting(db, "default_lead_days", "7") or 7)
        except ValueError:
            values["lead_days"] = 7
    values = _normalize_schedule(values, today=today)
    now = now_local()
    event = Event(
        id=str(uuid.uuid4()),
        title=values["title"].strip(),
        category_id=values["category_id"],
        calendar_type=values["calendar_type"],
        lunar_month=values.get("lunar_month"),
        lunar_day=values.get("lunar_day"),
        lunar_is_leap=bool(values.get("lunar_is_leap", False)),
        next_due_date=values["next_due_date"],
        repeat_unit=values["repeat_unit"],
        repeat_interval=int(values.get("repeat_interval") or 1),
        repeat_mode=values["repeat_mode"],
        anchor_month=values.get("anchor_month"),
        anchor_day=values.get("anchor_day"),
        lead_days=int(values.get("lead_days") if values.get("lead_days") is not None else 7),
        note=values.get("note") or "",
        archived=False,
        rev=1,
        edited_at=now,
        created_at=now,
        updated_at=now,
    )
    db.add(event)
    db.flush()
    log_change(db, "event", event.id, event.rev)
    db.commit()
    db.refresh(event)
    return event


def update_event(db: OrmSession, event: Event, payload: EventUpdate, today: date | None = None) -> Event:
    today = today or today_local()
    raw = payload.model_dump(exclude_unset=True)
    if "category_id" in raw and raw["category_id"]:
        get_category_or_404(db, raw["category_id"])
    merged = {
        "title": raw.get("title", event.title),
        "category_id": raw.get("category_id", event.category_id),
        "calendar_type": raw.get("calendar_type", event.calendar_type),
        "lunar_month": raw.get("lunar_month", event.lunar_month),
        "lunar_day": raw.get("lunar_day", event.lunar_day),
        "lunar_is_leap": raw.get("lunar_is_leap", event.lunar_is_leap),
        "next_due_date": raw.get("next_due_date", event.next_due_date),
        "repeat_unit": raw.get("repeat_unit", event.repeat_unit),
        "repeat_interval": raw.get("repeat_interval", event.repeat_interval),
        "repeat_mode": raw.get("repeat_mode", event.repeat_mode),
        "lead_days": raw.get("lead_days", event.lead_days),
        "note": raw.get("note", event.note),
        "anchor_month": event.anchor_month,
        "anchor_day": event.anchor_day,
    }
    schedule_keys = {"calendar_type", "lunar_month", "lunar_day", "lunar_is_leap", "next_due_date", "repeat_unit", "repeat_interval", "repeat_mode"}
    schedule_changed = bool(schedule_keys & set(raw.keys()))
    if schedule_changed:
        if merged["calendar_type"] == "lunar":
            changed_lunar = bool({"calendar_type", "lunar_month", "lunar_day", "lunar_is_leap", "repeat_unit", "repeat_interval", "repeat_mode"} & set(raw.keys()))
            if changed_lunar or event.calendar_type != "lunar" or "next_due_date" in raw:
                merged = _normalize_schedule(merged, today=today, existing=event)
        else:
            merged = _normalize_schedule(merged, today=today, existing=event)
    if "archived" in raw and raw["archived"] is not None:
        event.archived = bool(raw["archived"])
    for key in ("title", "category_id", "calendar_type", "lunar_month", "lunar_day", "lunar_is_leap", "next_due_date", "repeat_unit", "repeat_interval", "repeat_mode", "anchor_month", "anchor_day", "lead_days", "note"):
        if key in merged:
            setattr(event, key, merged[key])
    if event.title:
        event.title = event.title.strip()
    now = now_local()
    event.rev += 1
    event.edited_at = now
    event.updated_at = now
    log_change(db, "event", event.id, event.rev)
    db.commit()
    db.refresh(event)
    return event


def complete_event(db: OrmSession, event: Event, done_on: date | None = None, note: str = "", today: date | None = None) -> Event:
    if event.deleted_at:
        raise HTTPException(status_code=404, detail="事件不存在")
    if event.archived:
        raise HTTPException(status_code=409, detail="事件已完成归档")
    done_on = done_on or today or today_local()
    from_due = event.next_due_date
    now = now_local()
    to_due = advance_after_complete(event, from_due, done_on)
    if to_due is None:
        event.archived = True
    else:
        event.next_due_date = to_due
        if event.repeat_mode == "after_completion" and event.calendar_type == "solar":
            event.anchor_month = to_due.month
            event.anchor_day = to_due.day
    event.last_completed_at = now
    event.rev += 1
    event.edited_at = now
    event.updated_at = now
    log = EventLog(
        id=str(uuid.uuid4()),
        event_id=event.id,
        action="complete",
        happened_at=now,
        from_due_date=from_due,
        to_due_date=to_due,
        note=note or "",
        created_at=now,
    )
    db.add(log)
    log_change(db, "event", event.id, event.rev)
    log_change(db, "event_log", log.id, 1)
    db.commit()
    db.refresh(event)
    return event


def delete_event(db: OrmSession, event: Event) -> None:
    """删除事件：事件本身只做软删除（墓碑保留、不提供事件回收站）；
    其名下的附件立即转入附件回收站（30 天内可下载/恢复）。"""
    now = now_local()
    event.deleted_at = now
    event.updated_at = now
    event.rev += 1
    log_change(db, "event", event.id, event.rev, "delete")
    overflow_files = move_event_attachments_to_trash(db, event.id, now)
    db.commit()
    purge_trash_files(overflow_files)


def event_status(event: Event, today: date) -> tuple[str, int | None]:
    if event.archived:
        return "completed", None
    days = (event.next_due_date - today).days
    if days < 0:
        return "overdue", days
    if days == 0:
        return "today", 0
    if days <= 7:
        return "upcoming", days
    return "later", days


def event_lunar_label(event: Event) -> str:
    if event.calendar_type == "lunar" and event.lunar_month and event.lunar_day:
        return lunar_label(event.lunar_month, event.lunar_day, bool(event.lunar_is_leap))
    return ""


def serialize_log(log: EventLog) -> dict:
    return {
        "id": log.id,
        "event_id": log.event_id,
        "action": log.action,
        "happened_at": _iso(log.happened_at),
        "from_due_date": log.from_due_date.isoformat() if log.from_due_date else None,
        "to_due_date": log.to_due_date.isoformat() if log.to_due_date else None,
        "note": log.note,
    }


def serialize_event(event: Event, today: date | None = None, *, logs: bool = False, attachments: list[dict] | None = None) -> dict:
    today = today or today_local()
    status, days = event_status(event, today)
    cat = event.category
    out = {
        "id": event.id,
        "title": event.title,
        "category_id": event.category_id,
        "category_name": cat.name if cat else "",
        "calendar_type": event.calendar_type,
        "lunar_month": event.lunar_month,
        "lunar_day": event.lunar_day,
        "lunar_is_leap": bool(event.lunar_is_leap),
        "lunar_label": event_lunar_label(event),
        "next_due_date": event.next_due_date.isoformat(),
        "repeat_unit": event.repeat_unit,
        "repeat_interval": event.repeat_interval,
        "repeat_mode": event.repeat_mode,
        "lead_days": event.lead_days,
        "note": event.note,
        "archived": bool(event.archived),
        "last_completed_at": _iso(event.last_completed_at),
        "status": status,
        "days_until": days,
        "rev": event.rev,
        "created_at": _iso(event.created_at),
        "updated_at": _iso(event.updated_at),
    }
    if attachments is not None:
        out["attachments"] = attachments
        out["attachment_count"] = len(attachments)
        out["cover_thumb_url"] = attachments[0].get("thumb_url") if attachments else None
    if logs:
        out["logs"] = [serialize_log(l) for l in event.logs if l]
    return out


def next_reminder_dates(event: Event, today: date | None = None) -> list[date]:
    today = today or today_local()
    if event.archived:
        return []
    if event.next_due_date < today:
        return []
    return [event.next_due_date - timedelta(days=int(event.lead_days or 0))]


__all__ = [
    "log_change", "create_event", "update_event", "complete_event", "delete_event",
    "event_status", "serialize_event", "serialize_log", "occurrences_between",
]
