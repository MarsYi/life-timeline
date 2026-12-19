from __future__ import annotations

from pathlib import Path

from fastapi import APIRouter, Depends, File, HTTPException, Query, Request, UploadFile
from fastapi.responses import FileResponse, Response
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..models import Event
from ..schemas import TrashRestoreIn
from ..security import get_current_user
from ..services import attachment_service as svc
from ..services.thumbnails import image_disk_path

router = APIRouter(tags=["attachments"], dependencies=[Depends(get_current_user)])


def _serve_image(img, request: Request, variant: str) -> Response:
    etag = f'"{img.sha256}-{variant}"'
    headers = {"ETag": etag, "Cache-Control": "private, max-age=3600"}
    if request.headers.get("if-none-match") == etag:
        return Response(status_code=304, headers=headers)
    if variant == "thumb":
        path = image_disk_path(img.thumb_path)
        media_type = "image/jpeg"
    else:
        path = image_disk_path(img.file_path)
        media_type = img.mime
    return FileResponse(path, media_type=media_type, headers=headers)


@router.post("/events/{event_id}/attachments", status_code=201)
def add_attachments_api(event_id: str, files: list[UploadFile] = File(...), db: OrmSession = Depends(get_db)):
    event = db.get(Event, event_id)
    if not event or event.deleted_at is not None:
        raise HTTPException(status_code=404, detail="事件不存在")
    rows = svc.add_attachments(db, event, files)
    return {"items": [svc.serialize_attachment(r) for r in rows]}


@router.delete("/events/{event_id}/attachments/{attachment_id}")
def delete_attachment_api(event_id: str, attachment_id: str, db: OrmSession = Depends(get_db)):
    event, img = svc.get_event_attachment_or_404(db, event_id, attachment_id)
    svc.delete_attachment(db, event, img)
    return {"ok": True, "trashed": True}


# ---------- 附件回收站（必须在 /attachments/{attachment_id} 之前注册，避免 "trash" 被当作 ID） ----------


@router.get("/attachments/trash")
def list_trash_api(db: OrmSession = Depends(get_db)):
    return svc.list_trash(db)


@router.delete("/attachments/trash")
def clear_trash_api(db: OrmSession = Depends(get_db)):
    return {"ok": True, "purged": svc.purge_all_trash(db)}


@router.get("/attachments/trash/{attachment_id}")
def get_trash_image(
    attachment_id: str,
    request: Request,
    variant: str = Query(default="original", pattern="^(thumb|original)$"),
    db: OrmSession = Depends(get_db),
):
    img = svc.get_trashed_attachment_or_404(db, attachment_id)
    return _serve_image(img, request, variant)


@router.get("/attachments/trash/{attachment_id}/download")
def download_trash_image(attachment_id: str, db: OrmSession = Depends(get_db)):
    img = svc.get_trashed_attachment_or_404(db, attachment_id)
    path = image_disk_path(img.file_path)
    filename = f"票据附件-{img.id[:8]}{path.suffix or Path(img.file_path).suffix}"
    return FileResponse(
        path,
        media_type=img.mime,
        filename=filename,
        headers={"Cache-Control": "no-store"},
    )


@router.post("/attachments/trash/{attachment_id}/restore")
def restore_trash_api(attachment_id: str, body: TrashRestoreIn | None = None, db: OrmSession = Depends(get_db)):
    img = svc.get_trashed_attachment_or_404(db, attachment_id)
    target_event_id = body.event_id if body else None
    row, target = svc.restore_attachment(db, img, target_event_id)
    return {"attachment": svc.serialize_attachment(row), "event_id": target.id, "event_title": target.title}


@router.delete("/attachments/trash/{attachment_id}")
def purge_trash_api(attachment_id: str, db: OrmSession = Depends(get_db)):
    img = svc.get_trashed_attachment_or_404(db, attachment_id)
    svc.purge_attachment(db, img)
    return {"ok": True}


@router.get("/attachments/{attachment_id}")
def get_image(
    attachment_id: str,
    request: Request,
    variant: str = Query(default="original", pattern="^(thumb|original)$"),
    db: OrmSession = Depends(get_db),
):
    img = svc.get_attachment_or_404(db, attachment_id)
    return _serve_image(img, request, variant)
