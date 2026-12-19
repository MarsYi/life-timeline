from __future__ import annotations

from sqlalchemy.orm import Session as OrmSession

from ..models import ChangeLog
from ..timeutil import now_local


def log_change(db: OrmSession, entity_type: str, entity_id: str, rev: int, op: str = "upsert") -> None:
    """记录实体变更（供第二阶段安卓端增量同步使用）。"""
    db.add(ChangeLog(entity_type=entity_type, entity_id=entity_id, rev=rev, op=op, changed_at=now_local()))
