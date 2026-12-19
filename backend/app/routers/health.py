from fastapi import APIRouter, Depends
from fastapi.responses import JSONResponse
from sqlalchemy import text
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..timeutil import now_local, today_local

router = APIRouter()


@router.get("/health")
def health(db: OrmSession = Depends(get_db)):
    try:
        db.execute(text("SELECT 1"))
    except Exception as exc:  # noqa: BLE001
        # 数据库不可用时返回 503，让容器 healthcheck 能真实反映状态
        return JSONResponse(status_code=503, content={"status": "error", "db": "error", "message": str(exc)[:200]})
    return {
        "status": "ok",
        "db": "ok",
        "timezone": "Asia/Shanghai",
        "now": now_local().isoformat(timespec="seconds"),
        "today": today_local().isoformat(),
    }
