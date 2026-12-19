from __future__ import annotations

from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..models import NotificationLog
from ..security import get_current_user
from ..services.digest import send_daily_digest
from ..services.scheduler import scheduler_status

router = APIRouter(prefix="/notifications", tags=["notifications"], dependencies=[Depends(get_current_user)])


def _log_out(l: NotificationLog) -> dict:
    return {
        "id": l.id,
        "type": l.type,
        "biz_date": l.biz_date.isoformat(),
        "status": l.status,
        "error": l.error,
        "attempts": l.attempts,
        "sent_at": l.sent_at.isoformat(timespec="seconds") if l.sent_at else None,
        "created_at": l.created_at.isoformat(timespec="seconds"),
        "updated_at": l.updated_at.isoformat(timespec="seconds") if l.updated_at else None,
    }


@router.get("/logs")
def list_logs(limit: int = Query(default=30, ge=1, le=200), db: OrmSession = Depends(get_db)):
    rows = db.query(NotificationLog).order_by(NotificationLog.id.desc()).limit(limit).all()
    return {"items": [_log_out(r) for r in rows], "scheduler": scheduler_status()}


@router.post("/digest/run")
def run_digest(db: OrmSession = Depends(get_db)):
    return send_daily_digest(db)
