from __future__ import annotations

import json
from datetime import date

from sqlalchemy.orm import Session as OrmSession

from .config import settings
from .models import AppSetting, Category, User
from .security import hash_password
from .timeutil import now_local

PRESET_CATEGORIES = [
    ("00000000-0000-4000-8000-000000000001", "生日"),
    ("00000000-0000-4000-8000-000000000002", "证件"),
    ("00000000-0000-4000-8000-000000000003", "车辆保养"),
    ("00000000-0000-4000-8000-000000000004", "纪念日"),
    ("00000000-0000-4000-8000-000000000005", "其他"),
    ("00000000-0000-4000-8000-000000000006", "药品"),
    ("00000000-0000-4000-8000-000000000007", "家电数码"),
    ("00000000-0000-4000-8000-000000000008", "健康医疗"),
    ("00000000-0000-4000-8000-000000000009", "居家生活"),
    ("00000000-0000-4000-8000-000000000010", "工作学习"),
]

DEFAULT_SETTINGS = {
    "feishu_webhook": "",
    "feishu_secret": "",
    "feishu_enabled": "0",
    "holiday_remind_days": "7",
    "default_lead_days": "7",
    "holiday_last_sync": "",
}


def get_setting(db: OrmSession, key: str, default: str = "") -> str:
    row = db.get(AppSetting, key)
    return row.v if row else default


def set_setting(db: OrmSession, key: str, value: str) -> None:
    now = now_local()
    row = db.get(AppSetting, key)
    if row:
        row.v = value
        row.updated_at = now
    else:
        db.add(AppSetting(k=key, v=value, updated_at=now))


def get_json_setting(db: OrmSession, key: str, default):
    raw = get_setting(db, key, "")
    if not raw:
        return default
    try:
        return json.loads(raw)
    except Exception:
        return default


def seed_all(db: OrmSession) -> None:
    now = now_local()
    for idx, (cid, name) in enumerate(PRESET_CATEGORIES):
        if db.get(Category, cid) or db.query(Category).filter(Category.name == name).first():
            continue
        db.add(Category(id=cid, name=name, sort_order=idx + 1, is_preset=True, created_at=now, updated_at=now))
    for k, v in DEFAULT_SETTINGS.items():
        if not db.get(AppSetting, k):
            db.add(AppSetting(k=k, v=v, updated_at=now))
    if db.query(User).count() == 0:
        password = settings.app_password or "change-me"
        db.add(User(username=settings.app_username or "admin", password_hash=hash_password(password), created_at=now, updated_at=now))
    db.commit()
