"""事件读侧查询与投影：搜索、排序、分页、日历与批量附件加载的唯一实现。"""
from __future__ import annotations

import calendar as pycalendar
from datetime import date, datetime

from sqlalchemy.orm import Session as OrmSession

from ..models import Event, EventAttachment, EventLog, Holiday
from ..timeutil import today_local
from .attachment_service import serialize_attachment
from .event_rules import effective_due_date, project_event, repeat_label
from .lunar import lunar_label
from .recurrence import occurrences_between


def _iso(dt: datetime | None) -> str | None:
    return dt.isoformat(timespec="milliseconds") if dt else None


def event_lunar_label(event: Event) -> str:
    if event.calendar_type == "lunar" and event.lunar_month and event.lunar_day:
        return lunar_label(event.lunar_month, event.lunar_day, bool(event.lunar_is_leap))
    return ""


def searchable_text(event: Event) -> str:
    return f"{event.title} {event.note} {event.category.name if event.category else ''} {event_lunar_label(event)}".lower()


def card_fields(event: Event, today: date) -> dict:
    due = project_event(event, today)
    due_date = effective_due_date(event, today)
    cat = event.category
    return {
        "id": event.id,
        "title": event.title,
        "category_id": event.category_id,
        "category_name": cat.name if cat else "",
        "mode": getattr(event, "mode", "reminder") or "reminder",
        "calendar_type": event.calendar_type,
        "lunar_month": event.lunar_month,
        "lunar_day": event.lunar_day,
        "lunar_is_leap": bool(event.lunar_is_leap),
        "lunar_label": event_lunar_label(event),
        "next_due_date": due_date.isoformat(),
        "purchased_on": event.purchased_on.isoformat() if event.purchased_on else None,
        "repeat_unit": event.repeat_unit,
        "repeat_interval": event.repeat_interval,
        "repeat_mode": event.repeat_mode,
        "repeat_label": repeat_label(event.calendar_type, event.repeat_unit, event.repeat_interval, event.repeat_mode),
        "lead_days": event.lead_days,
        "note": event.note,
        "archived": bool(event.archived),
        "last_completed_at": _iso(event.last_completed_at),
        "status": due.status,
        "days_until": due.days_until,
        "rev": event.rev,
        "created_at": _iso(event.created_at),
        "updated_at": _iso(event.updated_at),
    }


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


def serialize_event(
    event: Event,
    today: date | None = None,
    *,
    logs: bool = False,
    attachments: list[dict] | None = None,
) -> dict:
    today = today or today_local()
    out = card_fields(event, today)
    if attachments is not None:
        out["attachments"] = attachments
        out["attachment_count"] = len(attachments)
        out["cover_thumb_url"] = attachments[0].get("thumb_url") if attachments else None
    if logs:
        out["logs"] = [serialize_log(l) for l in event.logs if l]
    return out


def attachments_by_event(db: OrmSession, event_ids) -> dict[str, list[EventAttachment]]:
    ids = list(dict.fromkeys(event_ids))
    if not ids:
        return {}
    rows = (
        db.query(EventAttachment)
        .filter(EventAttachment.event_id.in_(ids), EventAttachment.deleted_at.is_(None))
        .order_by(EventAttachment.event_id.asc(), EventAttachment.sort_order.asc(), EventAttachment.created_at.asc())
        .all()
    )
    grouped: dict[str, list[EventAttachment]] = {}
    for row in rows:
        grouped.setdefault(row.event_id, []).append(row)
    return grouped


def query_events(
    db: OrmSession,
    *,
    q: str | None = None,
    category_id: str | None = None,
    include_archived: bool = True,
) -> list[Event]:
    query = db.query(Event).filter(Event.deleted_at.is_(None))
    if not include_archived:
        query = query.filter(Event.archived.is_(False))
    if category_id:
        query = query.filter(Event.category_id == category_id)
    rows = query.all()
    keyword = (q or "").strip().lower()
    if keyword:
        rows = [ev for ev in rows if keyword in searchable_text(ev)]
    today = today_local()
    rows.sort(key=lambda ev: (bool(ev.archived), effective_due_date(ev, today), ev.created_at))
    return rows


def serialize_detail(db: OrmSession, event: Event, today: date | None = None) -> dict:
    today = today or today_local()
    atts = attachments_by_event(db, [event.id]).get(event.id, [])
    return serialize_event(
        event,
        today,
        logs=True,
        attachments=[serialize_attachment(a) for a in atts],
    )


def list_events(
    db: OrmSession,
    *,
    q: str | None = None,
    category_id: str | None = None,
    include_archived: bool = True,
) -> dict:
    today = today_local()
    rows = query_events(db, q=q, category_id=category_id, include_archived=include_archived)
    att_map = attachments_by_event(db, [ev.id for ev in rows])
    items = [
        serialize_event(ev, today, attachments=[serialize_attachment(a) for a in att_map.get(ev.id, [])])
        for ev in rows
    ]
    return {"items": items, "total": len(items)}


def serialize_card(ev: Event, today: date, atts: list[EventAttachment]) -> dict:
    card = card_fields(ev, today)
    serialized = [serialize_attachment(a) for a in atts]
    card["sort_date"] = card["next_due_date"]
    card["attachment_count"] = len(serialized)
    card["cover_thumb_url"] = serialized[0]["thumb_url"] if serialized else None
    return card


def list_timeline(
    db: OrmSession,
    *,
    q: str | None = None,
    category_id: str | None = None,
    mode: str | None = None,
    page: int = 1,
    page_size: int = 20,
) -> dict:
    today = today_local()
    rows = query_events(db, q=q, category_id=category_id, include_archived=True)
    if mode == "record":
        rows = [ev for ev in rows if (getattr(ev, "mode", "reminder") or "reminder") == "record"]
        rows.sort(key=lambda ev: (ev.next_due_date, ev.created_at), reverse=True)
    elif mode == "reminder":
        rows = [ev for ev in rows if (getattr(ev, "mode", "reminder") or "reminder") != "record"]
    total = len(rows)
    start = (page - 1) * page_size
    page_rows = rows[start:start + page_size]
    att_map = attachments_by_event(db, [ev.id for ev in page_rows])
    items = [serialize_card(ev, today, att_map.get(ev.id, [])) for ev in page_rows]
    return {"items": items, "total": total, "page": page, "page_size": page_size}


def calendar_month(db: OrmSession, year: int, month: int) -> dict:
    last_day = pycalendar.monthrange(year, month)[1]
    start = date(year, month, 1)
    end = date(year, month, last_day)
    today = today_local()
    days: dict[str, dict] = {}

    def bucket(d: date) -> dict:
        key = d.isoformat()
        if key not in days:
            days[key] = {"date": key, "holidays": [], "events": []}
        return days[key]

    holidays = db.query(Holiday).filter(Holiday.date >= start, Holiday.date <= end).order_by(Holiday.date.asc()).all()
    for h in holidays:
        bucket(h.date)["holidays"].append({"name": h.name, "is_off_day": bool(h.is_off_day)})

    events = db.query(Event).filter(Event.deleted_at.is_(None), Event.archived.is_(False)).all()
    for ev in events:
        for d, is_real in occurrences_between(ev, start, end, today):
            status = project_event(ev, today).status
            if not is_real:
                status = "projected"
            bucket(d)["events"].append(
                {
                    "id": ev.id,
                    "title": ev.title,
                    "category_id": ev.category_id,
                    "category_name": ev.category.name if ev.category else "",
                    "status": status,
                    "is_real": is_real,
                    "next_due_date": effective_due_date(ev, today).isoformat(),
                    "lunar_label": event_lunar_label(ev),
                }
            )
    out_days = []
    for key in sorted(days.keys()):
        item = days[key]
        item["events"].sort(key=lambda e: e["title"])
        out_days.append(item)
    return {"year": year, "month": month, "days": out_days}
