from __future__ import annotations

import calendar as pycalendar
from datetime import date

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..models import Event, Holiday
from ..security import get_current_user
from ..services.attachment_service import event_attachments, serialize_attachment
from ..services.event_service import event_lunar_label, event_status, serialize_event
from ..services.recurrence import occurrences_between
from ..timeutil import today_local

router = APIRouter(tags=["timeline"], dependencies=[Depends(get_current_user)])


@router.get("/timeline")
def timeline(
    q: str | None = Query(default=None),
    category_id: str | None = Query(default=None),
    page: int = Query(default=1, ge=1),
    page_size: int = Query(default=20, ge=1, le=100),
    db: OrmSession = Depends(get_db),
):
    today = today_local()
    keyword = (q or "").strip().lower()
    entries: list[dict] = []
    events = db.query(Event).filter(Event.deleted_at.is_(None)).all()
    for ev in events:
        if category_id and ev.category_id != category_id:
            continue
        searchable = f"{ev.title} {ev.note} {ev.category.name if ev.category else ''} {event_lunar_label(ev)}".lower()
        if keyword and keyword not in searchable:
            continue
        status, days = event_status(ev, today)
        atts = [serialize_attachment(a) for a in event_attachments(db, ev.id)]
        entries.append(
            {
                "id": ev.id,
                "title": ev.title,
                "sort_date": ev.next_due_date.isoformat(),
                "created_at": ev.created_at.isoformat(timespec="milliseconds"),
                "category_id": ev.category_id,
                "category_name": ev.category.name if ev.category else "",
                "calendar_type": ev.calendar_type,
                "lunar_label": event_lunar_label(ev),
                "next_due_date": ev.next_due_date.isoformat(),
                "repeat_unit": ev.repeat_unit,
                "repeat_interval": ev.repeat_interval,
                "repeat_mode": ev.repeat_mode,
                "lead_days": ev.lead_days,
                "note": ev.note,
                "archived": bool(ev.archived),
                "status": status,
                "days_until": days,
                "last_completed_at": ev.last_completed_at.isoformat(timespec="milliseconds") if ev.last_completed_at else None,
                "attachment_count": len(atts),
                "cover_thumb_url": atts[0]["thumb_url"] if atts else None,
            }
        )
    entries.sort(key=lambda e: (e["archived"], e["sort_date"], e["created_at"]))
    total = len(entries)
    start = (page - 1) * page_size
    return {"items": entries[start:start + page_size], "total": total, "page": page, "page_size": page_size}


@router.get("/calendar")
def calendar_view(
    year: int = Query(ge=2000, le=2100),
    month: int = Query(ge=1, le=12),
    db: OrmSession = Depends(get_db),
):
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
        for d, is_real in occurrences_between(ev, start, end):
            status, _days = event_status(ev, today)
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
                    "next_due_date": ev.next_due_date.isoformat(),
                    "lunar_label": event_lunar_label(ev),
                }
            )
    out_days = []
    for key in sorted(days.keys()):
        item = days[key]
        item["events"].sort(key=lambda e: e["title"])
        out_days.append(item)
    return {"year": year, "month": month, "days": out_days}
