"""附件回收站生命周期：拥有回收站规则、事务提交与提交后的磁盘文件清理。"""
from __future__ import annotations

import math
from datetime import datetime, timedelta

from sqlalchemy import or_
from sqlalchemy.orm import Session as OrmSession

from ..config import settings
from ..models import Event, EventAttachment
from ..timeutil import now_local
from .attachment_service import event_attachments, touch_event
from .changelog import log_change
from .thumbnails import remove_file


class AttachmentTrashError(Exception):
    def __init__(self, detail: str, *, status_code: int = 404):
        super().__init__(detail)
        self.detail = detail
        self.status_code = status_code


def _iso(dt: datetime | None) -> str | None:
    return dt.isoformat(timespec="milliseconds") if dt else None


def _purge_files(files: list[tuple[str, str]]) -> None:
    for original, thumb in files:
        remove_file(original)
        remove_file(thumb)


def _commit_and_purge(db: OrmSession, files: list[tuple[str, str]]) -> None:
    db.commit()
    _purge_files(files)


def _trash(db: OrmSession, img: EventAttachment, now: datetime) -> None:
    img.deleted_at = now
    img.updated_at = now
    log_change(db, "attachment", img.id, 1, "delete")


def _purge_row(db: OrmSession, img: EventAttachment, files: list[tuple[str, str]]) -> None:
    files.append((img.file_path, img.thumb_path))
    log_change(db, "attachment", img.id, 1, "purge")
    db.delete(img)


def _enforce_trash_cap(db: OrmSession) -> list[tuple[str, str]]:
    """回收站超过上限时，按进入时间从早到晚物理删除多出的条目（不立即提交）。"""
    max_items = max(0, int(settings.trash_max_items))
    rows = (
        db.query(EventAttachment)
        .filter(EventAttachment.deleted_at.is_not(None))
        .order_by(EventAttachment.deleted_at.asc(), EventAttachment.id.asc())
        .all()
    )
    overflow = len(rows) - max_items
    files: list[tuple[str, str]] = []
    if overflow > 0:
        for row in rows[:overflow]:
            _purge_row(db, row, files)
    return files


def _resolve_active_attachment(db: OrmSession, event_id: str, attachment_id: str) -> tuple[Event, EventAttachment]:
    event = db.get(Event, event_id)
    if not event or event.deleted_at is not None:
        raise AttachmentTrashError("事件不存在")
    img = db.get(EventAttachment, attachment_id)
    if not img or img.event_id != event.id or img.deleted_at is not None:
        raise AttachmentTrashError("附件不存在")
    return event, img


def get_trashed_attachment(db: OrmSession, attachment_id: str) -> EventAttachment:
    img = db.get(EventAttachment, attachment_id)
    if not img or img.deleted_at is None:
        raise AttachmentTrashError("回收站中不存在该附件")
    return img


def trash_attachment(db: OrmSession, event_id: str, attachment_id: str) -> None:
    """删除附件 = 立即移入附件回收站（文件保留，等待恢复/下载或到期清理）。"""
    event, img = _resolve_active_attachment(db, event_id, attachment_id)
    now = now_local()
    _trash(db, img, now)
    touch_event(db, event)
    db.flush()
    files = _enforce_trash_cap(db)
    _commit_and_purge(db, files)


def trash_event_attachments(db: OrmSession, event_id: str, now: datetime | None = None) -> None:
    """删除事件时把其名下仍在使用的附件全部转入回收站；提交当前事务并清理溢出文件。"""
    now = now or now_local()
    rows = (
        db.query(EventAttachment)
        .filter(EventAttachment.event_id == event_id, EventAttachment.deleted_at.is_(None))
        .all()
    )
    for att in rows:
        _trash(db, att, now)
    db.flush()
    files = _enforce_trash_cap(db)
    _commit_and_purge(db, files)


def _trash_out(img: EventAttachment, event: Event | None, now: datetime) -> dict:
    base = f"/api/attachments/trash/{img.id}"
    retention_days = max(0, int(settings.trash_retention_days))
    trashed_at = img.deleted_at or now
    expires_at = trashed_at + timedelta(days=retention_days)
    days_left = max(0, math.ceil((expires_at - now).total_seconds() / 86400))
    return {
        "id": img.id,
        "event_id": img.event_id,
        "event_title": event.title if event else "",
        "event_deleted": bool(event is None or event.deleted_at is not None),
        "sort_order": img.sort_order,
        "sha256": img.sha256,
        "mime": img.mime,
        "size_bytes": img.size_bytes,
        "width": img.width,
        "height": img.height,
        "thumb_url": f"{base}?variant=thumb&v={img.sha256[:12]}",
        "original_url": f"{base}?variant=original&v={img.sha256[:12]}",
        "download_url": f"{base}/download",
        "trashed_at": _iso(trashed_at),
        "expires_at": _iso(expires_at),
        "days_left": days_left,
        "created_at": _iso(img.created_at),
    }


def list_trash(db: OrmSession, now: datetime | None = None) -> dict:
    now = now or now_local()
    rows = (
        db.query(EventAttachment)
        .filter(EventAttachment.deleted_at.is_not(None))
        .order_by(EventAttachment.deleted_at.desc(), EventAttachment.id.asc())
        .all()
    )
    event_ids = {r.event_id for r in rows}
    events = {e.id: e for e in db.query(Event).filter(Event.id.in_(event_ids)).all()} if event_ids else {}
    items = [_trash_out(r, events.get(r.event_id), now) for r in rows]
    return {
        "items": items,
        "total": len(items),
        "max_items": max(0, int(settings.trash_max_items)),
        "retention_days": max(0, int(settings.trash_retention_days)),
    }


def restore_attachment(db: OrmSession, attachment_id: str, target_event_id: str | None = None) -> tuple[EventAttachment, Event]:
    """把回收站里的附件恢复到原事件或指定事件，附件 ID 保持不变。"""
    img = get_trashed_attachment(db, attachment_id)
    target_id = (target_event_id or "").strip() or img.event_id
    target = db.get(Event, target_id)
    if not target or target.deleted_at is not None:
        raise AttachmentTrashError("目标事件不存在或已删除，请选择要恢复到的其他事件")
    existing = event_attachments(db, target.id)
    img.event_id = target.id
    img.sort_order = max([a.sort_order for a in existing], default=-1) + 1
    img.deleted_at = None
    img.updated_at = now_local()
    log_change(db, "attachment", img.id, 1, "upsert")
    touch_event(db, target)
    db.commit()
    db.refresh(img)
    db.refresh(target)
    return img, target


def purge_attachment(db: OrmSession, attachment_id: str) -> None:
    """从回收站彻底删除（数据库行 + 原图 + 缩略图）。"""
    img = get_trashed_attachment(db, attachment_id)
    files: list[tuple[str, str]] = []
    _purge_row(db, img, files)
    _commit_and_purge(db, files)


def purge_all_trash(db: OrmSession) -> int:
    rows = db.query(EventAttachment).filter(EventAttachment.deleted_at.is_not(None)).all()
    files: list[tuple[str, str]] = []
    for row in rows:
        _purge_row(db, row, files)
    _commit_and_purge(db, files)
    return len(rows)


def sweep_attachments(db: OrmSession, now: datetime | None = None) -> dict:
    """每日兜底扫描：1) 清理回收站中超过保留天数的附件；2) 把所属事件已删除的遗漏附件补进回收站；3) 执行 100 张上限。"""
    now = now or now_local()
    retention_days = max(0, int(settings.trash_retention_days))
    cutoff = now - timedelta(days=retention_days)
    files: list[tuple[str, str]] = []

    expired = (
        db.query(EventAttachment)
        .filter(EventAttachment.deleted_at.is_not(None), EventAttachment.deleted_at <= cutoff)
        .all()
    )
    for row in expired:
        _purge_row(db, row, files)
    db.flush()

    orphans = (
        db.query(EventAttachment)
        .outerjoin(Event, EventAttachment.event_id == Event.id)
        .filter(
            EventAttachment.deleted_at.is_(None),
            or_(Event.id.is_(None), Event.deleted_at.is_not(None)),
        )
        .all()
    )
    for att in orphans:
        _trash(db, att, now)
    db.flush()

    cap_files = _enforce_trash_cap(db)
    files.extend(cap_files)
    _commit_and_purge(db, files)
    return {
        "expired_purged": len(expired),
        "orphans_trashed": len(orphans),
        "cap_purged": len(cap_files),
    }
