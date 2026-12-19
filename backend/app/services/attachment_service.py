from __future__ import annotations

import uuid

from fastapi import HTTPException, UploadFile
from sqlalchemy.orm import Session as OrmSession

from ..models import Event, EventAttachment
from ..timeutil import now_local
from .changelog import log_change
from .thumbnails import (
    read_image_upload,
    save_image_files,
    sha256_hex,
)

# 说明：event_attachments.deleted_at 同时充当「进入附件回收站的时间」。
# - 为 NULL：正常挂在事件上的附件（仅当所属事件未删除时可访问）
# - 非 NULL：在回收站中，保留 trash_retention_days 天或最多 trash_max_items 张，可下载/恢复/彻底删除
# 不做按 sha256 的物理去重：每次上传都是独立附件 ID 与独立文件，删一张不影响另一张。


def serialize_attachment(img: EventAttachment) -> dict:
    base = f"/api/attachments/{img.id}"
    return {
        "id": img.id,
        "event_id": img.event_id,
        "sort_order": img.sort_order,
        "sha256": img.sha256,
        "mime": img.mime,
        "size_bytes": img.size_bytes,
        "width": img.width,
        "height": img.height,
        "thumb_url": f"{base}?variant=thumb&v={img.sha256[:12]}",
        "original_url": f"{base}?variant=original&v={img.sha256[:12]}",
    }


def event_attachments(db: OrmSession, event_id: str) -> list[EventAttachment]:
    return (
        db.query(EventAttachment)
        .filter(EventAttachment.event_id == event_id, EventAttachment.deleted_at.is_(None))
        .order_by(EventAttachment.sort_order.asc(), EventAttachment.created_at.asc())
        .all()
    )


def touch_event(db: OrmSession, event: Event) -> None:
    now = now_local()
    event.rev += 1
    event.edited_at = now
    event.updated_at = now
    log_change(db, "event", event.id, event.rev)


def add_attachments(db: OrmSession, event: Event, files: list[UploadFile]) -> list[EventAttachment]:
    if event.deleted_at:
        raise HTTPException(status_code=404, detail="事件不存在")
    if not files:
        raise HTTPException(status_code=422, detail="至少选择一张图片")
    existing = event_attachments(db, event.id)
    now = now_local()
    next_order = max([a.sort_order for a in existing], default=-1) + 1
    rows: list[EventAttachment] = []
    for idx, upload in enumerate(files):
        data, mime, ext, width, height, thumb = read_image_upload(upload)
        image_id = str(uuid.uuid4())
        original_rel, thumb_rel = save_image_files(data, thumb, ext, event.id, image_id)
        row = EventAttachment(
            id=image_id,
            event_id=event.id,
            sort_order=next_order + idx,
            sha256=sha256_hex(data),
            mime=mime,
            size_bytes=len(data),
            width=width,
            height=height,
            file_path=original_rel,
            thumb_path=thumb_rel,
            uploaded=True,
            created_at=now,
            updated_at=now,
        )
        db.add(row)
        db.flush()
        log_change(db, "attachment", row.id, 1)
        rows.append(row)
    touch_event(db, event)
    db.commit()
    for row in rows:
        db.refresh(row)
    return rows


def get_attachment_or_404(db: OrmSession, attachment_id: str) -> EventAttachment:
    img = db.get(EventAttachment, attachment_id)
    if not img or img.deleted_at is not None:
        raise HTTPException(status_code=404, detail="图片不存在")
    event = db.get(Event, img.event_id)
    if not event or event.deleted_at is not None:
        raise HTTPException(status_code=404, detail="图片不存在")
    return img
