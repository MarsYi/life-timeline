from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..models import Event
from ..schemas import CompleteIn, EventCreate, EventUpdate
from ..security import get_current_user
from ..services.event_query import list_events as query_list_events, serialize_detail
from ..services.event_service import (
    complete_event,
    create_event,
    delete_event,
    update_event,
)

router = APIRouter(prefix="/events", tags=["events"], dependencies=[Depends(get_current_user)])


@router.get("")
def list_events(
    q: str | None = Query(default=None),
    category_id: str | None = Query(default=None),
    include_archived: bool = Query(default=True),
    db: OrmSession = Depends(get_db),
):
    return query_list_events(db, q=q, category_id=category_id, include_archived=include_archived)


@router.post("", status_code=201)
def create_event_api(body: EventCreate, db: OrmSession = Depends(get_db)):
    event = create_event(db, body)
    return serialize_detail(db, event)


@router.get("/{event_id}")
def get_event(event_id: str, db: OrmSession = Depends(get_db)):
    event = db.get(Event, event_id)
    if not event or event.deleted_at is not None:
        raise HTTPException(status_code=404, detail="事件不存在")
    return serialize_detail(db, event)


@router.put("/{event_id}")
def update_event_api(event_id: str, body: EventUpdate, db: OrmSession = Depends(get_db)):
    event = db.get(Event, event_id)
    if not event or event.deleted_at is not None:
        raise HTTPException(status_code=404, detail="事件不存在")
    event = update_event(db, event, body)
    return serialize_detail(db, event)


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
    return serialize_detail(db, event)
