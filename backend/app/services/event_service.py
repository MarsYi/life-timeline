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
from .attachment_trash import trash_event_attachments
from .changelog import log_change
from .event_rules import effective_due_date, normalize_schedule
from .recurrence import advance_after_complete


def get_category_or_404(db: OrmSession, category_id: str) -> Category:
    cat = db.get(Category, category_id)
    if not cat:
        raise HTTPException(status_code=422, detail="分类不存在")
    return cat


def create_event(db: OrmSession, payload: EventCreate, today: date | None = None) -> Event:
    today = today or today_local()
    get_category_or_404(db, payload.category_id)
    values = payload.model_dump()
    mode = values.get("mode") or "reminder"
    if mode == "record":
        due = values.get("next_due_date")
        if due is None:
            raise HTTPException(status_code=422, detail="记录事件需要填写发生日期")
        if due > today:
            raise HTTPException(status_code=422, detail="记录日期不能晚于今天")
        values["calendar_type"] = "solar"
        values["lunar_month"] = None
        values["lunar_day"] = None
        values["lunar_is_leap"] = False
        values["repeat_unit"] = "none"
        values["repeat_interval"] = 1
        values["repeat_mode"] = "fixed_schedule"
        values["lead_days"] = 0
    elif values.get("lead_days") is None:
        try:
            values["lead_days"] = int(get_setting(db, "default_lead_days", "7") or 7)
        except ValueError:
            values["lead_days"] = 7
    values = normalize_schedule(values, today=today)
    now = now_local()
    event = Event(
        id=str(uuid.uuid4()),
        title=values["title"].strip(),
        category_id=values["category_id"],
        mode=mode,
        calendar_type=values["calendar_type"],
        lunar_month=values.get("lunar_month"),
        lunar_day=values.get("lunar_day"),
        lunar_is_leap=bool(values.get("lunar_is_leap", False)),
        next_due_date=values["next_due_date"],
        purchased_on=values.get("purchased_on"),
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
        "mode": raw.get("mode") or getattr(event, "mode", "reminder") or "reminder",
        "calendar_type": raw.get("calendar_type", event.calendar_type),
        "lunar_month": raw.get("lunar_month", event.lunar_month),
        "lunar_day": raw.get("lunar_day", event.lunar_day),
        "lunar_is_leap": raw.get("lunar_is_leap", event.lunar_is_leap),
        "next_due_date": raw.get("next_due_date", event.next_due_date),
        "purchased_on": raw.get("purchased_on", event.purchased_on),
        "repeat_unit": raw.get("repeat_unit", event.repeat_unit),
        "repeat_interval": raw.get("repeat_interval", event.repeat_interval),
        "repeat_mode": raw.get("repeat_mode", event.repeat_mode),
        "lead_days": raw.get("lead_days", event.lead_days),
        "note": raw.get("note", event.note),
        "anchor_month": event.anchor_month,
        "anchor_day": event.anchor_day,
    }
    schedule_keys = {"mode", "calendar_type", "lunar_month", "lunar_day", "lunar_is_leap", "next_due_date", "repeat_unit", "repeat_interval", "repeat_mode"}
    schedule_changed = bool(schedule_keys & set(raw.keys()))
    if merged["mode"] == "record":
        due = merged.get("next_due_date")
        if due is None:
            raise HTTPException(status_code=422, detail="记录事件需要填写发生日期")
        if due > today:
            raise HTTPException(status_code=422, detail="记录日期不能晚于今天")
        merged["calendar_type"] = "solar"
        merged["lunar_month"] = None
        merged["lunar_day"] = None
        merged["lunar_is_leap"] = False
        merged["repeat_unit"] = "none"
        merged["repeat_interval"] = 1
        merged["repeat_mode"] = "fixed_schedule"
        merged["lead_days"] = 0
        merged = normalize_schedule(merged, today=today)
    elif schedule_changed:
        if merged["calendar_type"] == "lunar":
            changed_lunar = bool({"calendar_type", "lunar_month", "lunar_day", "lunar_is_leap", "repeat_unit", "repeat_interval", "repeat_mode"} & set(raw.keys()))
            if changed_lunar or event.calendar_type != "lunar" or "next_due_date" in raw:
                merged = normalize_schedule(merged, today=today)
        else:
            merged = normalize_schedule(merged, today=today)
    if merged["mode"] == "record":
        event.archived = False
    elif "archived" in raw and raw["archived"] is not None:
        event.archived = bool(raw["archived"])
    for key in ("title", "category_id", "mode", "calendar_type", "lunar_month", "lunar_day", "lunar_is_leap", "next_due_date", "purchased_on", "repeat_unit", "repeat_interval", "repeat_mode", "anchor_month", "anchor_day", "lead_days", "note"):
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
    if getattr(event, "mode", "reminder") == "record":
        raise HTTPException(status_code=422, detail="记录事件无需完成")
    if event.archived:
        raise HTTPException(status_code=409, detail="事件已完成归档")
    done_on = done_on or today or today_local()
    from_due = effective_due_date(event, done_on)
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
    trash_event_attachments(db, event.id, now=now)


def next_reminder_dates(event: Event, today: date | None = None) -> list[date]:
    today = today or today_local()
    if event.archived or getattr(event, "mode", "reminder") == "record":
        return []
    due = effective_due_date(event, today)
    if due < today:
        return []
    return [due - timedelta(days=int(event.lead_days or 0))]


__all__ = [
    "log_change", "create_event", "update_event", "complete_event", "delete_event",
]
