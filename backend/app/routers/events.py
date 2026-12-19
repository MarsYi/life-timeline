from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy import or_
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..models import Event
from ..schemas import CompleteIn, EventCreate, EventUpdate
from ..security import get_current_user
from ..services.attachment_service import event_attachments, serialize_attachment
from ..services.event_service import (
    complete_event,
    create_event,
    delete_event,
    serialize_event,
    update_event,
)
from ..timeutil import today_local

router = APIRouter(prefix="/events", tags=["events"], dependencies=[Depends(get_current_user)])


def _attachments_for(db: OrmSession, event_id: str) -> list[dict]:
    return [serialize_attachment(att) for att in event_attachments(db, event_id)]


def _serialize(db: OrmSession, event: Event) -> dict:
    atts = _attachments_for(db, event.id)
    return serialize_event(event, today_local(), logs=True, attachments=atts)


@router.get("")
def list_events(
    q: str | None = Query(default=None),
    category_id: str | None = Query(default=None),
    include_archived: bool = Query(default=True),
    db: OrmSession = Depends(get_db),
):
    query = db.query(Event).filter(Event.deleted_at.is_(None))
    if not include_archived:
        query = query.filter(Event.archived.is_(False))
    if category_id:
        query = query.filter(Event.category_id == category_id)
    if q and q.strip():
        like = f"%{q.strip()}%"
        query = query.filter(or_(Event.title.like(like), Event.note.like(like)))
    rows = query.order_by(Event.archived.asc(), Event.next_due_date.asc(), Event.created_at.desc()).all()
    items = []
    for ev in rows:
        atts = _attachments_for(db, ev.id)
        items.append(serialize_event(ev, today_local(), attachments=atts))
    return {"items": items, "total": len(items)}


@router.post("", status_code=201)
def create_event_api(body: EventCreate, db: OrmSession = Depends(get_db)):
    event = create_event(db, body)
    return _serialize(db, event)


@router.get("/{event_id}")
def get_event(event_id: str, db: OrmSession = Depends(get_db)):
    event = db.get(Event, event_id)
    if not event or event.deleted_at is not None:
        raise HTTPException(status_code=404, detail="事件不存在")
    return _serialize(db, event)


@router.put("/{event_id}")
def update_event_api(event_id: str, body: EventUpdate, db: OrmSession = Depends(get_db)):
    event = db.get(Event, event_id)
    if not event or event.deleted_at is not None:
        raise HTTPException(status_code=404, detail="事件不存在")
    event = update_event(db, event, body)
    return _serialize(db, event)


@router.delete("/{event_id}")
def delete_event_api(event_id: str, db: OrmSession = Depends(get_db)):
    event = db.get(Event, event_id)
    if not event or event.deleted_at is not None:
        raise HTTPException(status_code=404, detail="事件不存在")
    delete_event(db, event)
    return {"ok": True}


@router.post("/{event_id}/complete")
def complete_event_api(event_id: str, body: CompleteIn | None = None, db: OrmSession = Depends(get_db)):
    event = db.get(Event, event_id)
    if not event or event.deleted_at is not None:
        raise HTTPException(status_code=404, detail="事件不存在")
    body = body or CompleteIn()
    event = complete_event(db, event, done_on=body.done_on, note=body.note)
    return _serialize(db, event)
