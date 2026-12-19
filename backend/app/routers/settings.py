from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..schemas import SettingsIn
from ..security import get_current_user
from ..seed import get_setting, set_setting
from ..services import digest as digest_service

router = APIRouter(prefix="/settings", tags=["settings"], dependencies=[Depends(get_current_user)])


def _mask(value: str, *, head: int = 18, tail: int = 6) -> str:
    if not value:
        return ""
    if len(value) <= head + tail:
        return value[:4] + "****"
    return value[:head] + "****" + value[-tail:]


def _notify_settings(db: OrmSession) -> dict:
    webhook = get_setting(db, "feishu_webhook", "")
    secret = get_setting(db, "feishu_secret", "")
    return {
        "webhook_configured": bool(webhook),
        "webhook_masked": _mask(webhook),
        "secret_configured": bool(secret),
        "secret_masked": _mask(secret, head=3, tail=3) if secret else "",
        "enabled": get_setting(db, "feishu_enabled", "0") == "1",
        "holiday_remind_days": int(get_setting(db, "holiday_remind_days", "7") or 7),
        "default_lead_days": int(get_setting(db, "default_lead_days", "7") or 7),
        "holiday_last_sync": get_setting(db, "holiday_last_sync", ""),
    }


@router.get("/notify")
def get_notify_settings(db: OrmSession = Depends(get_db)):
    return _notify_settings(db)


@router.put("/notify")
def update_notify_settings(body: SettingsIn, db: OrmSession = Depends(get_db)):
    current_webhook = get_setting(db, "feishu_webhook", "")
    current_secret = get_setting(db, "feishu_secret", "")
    if body.webhook_url is not None:
        value = body.webhook_url.strip()
        if value and "****" not in value:
            if not (value.startswith("http://") or value.startswith("https://")):
                raise HTTPException(status_code=422, detail="webhook 必须以 http:// 或 https:// 开头")
            set_setting(db, "feishu_webhook", value)
    if body.secret is not None:
        value = body.secret.strip()
        if value and "****" not in value:
            set_setting(db, "feishu_secret", value)
    if body.enabled is not None:
        set_setting(db, "feishu_enabled", "1" if body.enabled else "0")
    if body.holiday_remind_days is not None:
        set_setting(db, "holiday_remind_days", str(body.holiday_remind_days))
    if body.default_lead_days is not None:
        set_setting(db, "default_lead_days", str(body.default_lead_days))
    db.commit()
    out = _notify_settings(db)
    out["secret_masked"] = "****" if current_secret and out["secret_configured"] else out["secret_masked"]
    return out


@router.post("/notify/test")
def test_notify(db: OrmSession = Depends(get_db)):
    return digest_service.send_test(db)
