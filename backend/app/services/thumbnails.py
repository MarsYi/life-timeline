from __future__ import annotations

import hashlib
import io
import uuid
from pathlib import Path

from fastapi import HTTPException, UploadFile
from PIL import Image, ImageOps, UnidentifiedImageError

from ..config import settings

MAX_IMAGE_BYTES = 20 * 1024 * 1024
THUMB_MAX = 800


def _detect_magic(data: bytes) -> tuple[str, str] | None:
    if data.startswith(b"\xff\xd8\xff"):
        return "image/jpeg", "jpg"
    if data.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png", "png"
    return None


def read_image_upload(upload: UploadFile) -> tuple[bytes, str, str, int, int, bytes]:
    """读取上传文件，返回 (原始字节, mime, 扩展名, 宽, 高, 缩略图 JPEG 字节)。"""
    chunks: list[bytes] = []
    total = 0
    while True:
        chunk = upload.file.read(1024 * 1024)
        if not chunk:
            break
        total += len(chunk)
        if total > MAX_IMAGE_BYTES:
            raise HTTPException(status_code=413, detail="单张图片不能超过 20MB")
        chunks.append(chunk)
    data = b"".join(chunks)
    if not data:
        raise HTTPException(status_code=422, detail="图片文件为空")
    magic = _detect_magic(data)
    if not magic:
        raise HTTPException(status_code=422, detail="仅支持 PNG 和 JPEG 图片")
    mime, ext = magic
    try:
        probe = Image.open(io.BytesIO(data))
        fmt = (probe.format or "").upper()
        probe.verify()
    except (UnidentifiedImageError, Exception) as exc:
        raise HTTPException(status_code=422, detail="图片文件损坏或格式不正确") from exc
    if fmt not in {"JPEG", "PNG"}:
        raise HTTPException(status_code=422, detail="仅支持 PNG 和 JPEG 图片")
    try:
        img = Image.open(io.BytesIO(data))
        img.load()
        img = ImageOps.exif_transpose(img)
        width, height = img.size
        if img.mode in ("RGBA", "LA") or (img.mode == "P" and "transparency" in img.info):
            rgba = img.convert("RGBA")
            bg = Image.new("RGB", rgba.size, (255, 255, 255))
            bg.paste(rgba, mask=rgba.split()[-1])
            thumb_src = bg
        else:
            thumb_src = img.convert("RGB")
        thumb_src.thumbnail((THUMB_MAX, THUMB_MAX), Image.Resampling.LANCZOS)
        out = io.BytesIO()
        thumb_src.save(out, format="JPEG", quality=85, optimize=True)
        thumb = out.getvalue()
    except HTTPException:
        raise
    except Exception as exc:
        raise HTTPException(status_code=422, detail="图片解析失败") from exc
    return data, mime, ext, width, height, thumb


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def save_image_files(data: bytes, thumb: bytes, ext: str, event_id: str, image_id: str | None = None) -> tuple[str, str]:
    image_id = image_id or str(uuid.uuid4())
    root = settings.upload_path
    folder = root / "attachments" / event_id
    thumbs = folder / "thumbs"
    thumbs.mkdir(parents=True, exist_ok=True)
    original_rel = f"attachments/{event_id}/{image_id}.{ext}"
    thumb_rel = f"attachments/{event_id}/thumbs/{image_id}.jpg"
    (root / original_rel).write_bytes(data)
    (root / thumb_rel).write_bytes(thumb)
    return original_rel, thumb_rel


def remove_file(rel_path: str | None) -> None:
    if not rel_path:
        return
    try:
        root = settings.upload_path.resolve()
        target = (root / rel_path).resolve()
        if root in target.parents and target.is_file():
            target.unlink()
    except Exception:
        pass


def image_disk_path(rel_path: str) -> Path:
    root = settings.upload_path.resolve()
    target = (root / rel_path).resolve()
    if root not in target.parents:
        raise HTTPException(status_code=404, detail="文件不存在")
    if not target.is_file():
        raise HTTPException(status_code=404, detail="文件不存在")
    return target
