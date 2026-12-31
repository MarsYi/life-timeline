from __future__ import annotations

from typing import Literal

from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..security import get_current_user
from ..services.event_query import calendar_month, list_timeline

router = APIRouter(tags=["timeline"], dependencies=[Depends(get_current_user)])


@router.get("/timeline")
def timeline(
    q: str | None = Query(default=None),
    category_id: str | None = Query(default=None),
    mode: Literal["reminder", "record"] | None = Query(default=None),
    page: int = Query(default=1, ge=1),
    page_size: int = Query(default=20, ge=1, le=100),
    db: OrmSession = Depends(get_db),
):
    return list_timeline(db, q=q, category_id=category_id, mode=mode, page=page, page_size=page_size)


@router.get("/calendar")
def calendar_view(
    year: int = Query(ge=2000, le=2100),
    month: int = Query(ge=1, le=12),
    db: OrmSession = Depends(get_db),
):
    return calendar_month(db, year, month)
