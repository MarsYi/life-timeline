from __future__ import annotations

from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..models import Holiday, HolidaySyncLog
from ..schemas import HolidayImportIn
from ..security import get_current_user
from ..seed import get_setting
from ..services import holiday_sync
from ..services.calendar_highlights import build_calendar_highlights
from ..timeutil import today_local

router = APIRouter(prefix="/holidays", tags=["holidays"], dependencies=[Depends(get_current_user)])


@router.get("/upcoming")
def upcoming_holidays(db: OrmSession = Depends(get_db)):
    return build_calendar_highlights(db)


@router.get("")
def list_holidays(year: int | None = Query(default=None, ge=2000, le=2100), db: OrmSession = Depends(get_db)):
    year = year or today_local().year
    rows = db.query(Holiday).filter(Holiday.year == year).order_by(Holiday.date.asc()).all()
    return {
        "year": year,
        "items": [
            {"date": r.date.isoformat(), "name": r.name, "is_off_day": bool(r.is_off_day), "year": r.year}
            for r in rows
        ],
    }


@router.get("/status")
def holiday_status(db: OrmSession = Depends(get_db)):
    logs = db.query(HolidaySyncLog).order_by(HolidaySyncLog.id.desc()).limit(20).all()
    return {
        "last_sync": get_setting(db, "holiday_last_sync", ""),
        "logs": [
            {
                "id": l.id,
                "year": l.year,
                "status": l.status,
                "message": l.message,
                "fetched_at": l.fetched_at.isoformat(timespec="seconds"),
            }
            for l in logs
        ],
    }


@router.post("/sync")
def sync_holidays_api(years: str | None = Query(default=None), db: OrmSession = Depends(get_db)):
    year_list = None
    if years:
        try:
            year_list = sorted({int(y) for y in years.split(",") if y.strip()})
        except ValueError:
            year_list = None
    results = holiday_sync.sync_holidays(db, year_list)
    return {"results": results, "last_sync": get_setting(db, "holiday_last_sync", "")}


@router.post("/import")
def import_holidays_api(body: HolidayImportIn, db: OrmSession = Depends(get_db)):
    results = holiday_sync.import_holidays_json(db, body.raw_json)
    return {"results": results, "last_sync": get_setting(db, "holiday_last_sync", "")}
