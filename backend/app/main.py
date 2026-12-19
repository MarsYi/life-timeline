from __future__ import annotations

import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse, JSONResponse

from .config import settings
from .db import SessionLocal, init_db
from .routers import (
    auth,
    categories,
    events,
    health,
    holidays,
    attachments,
    notifications,
    settings as settings_router,
    timeline,
)
from .seed import seed_all
from .security import get_client_ip, is_ip_blacklisted, is_loopback_ip
from .services.scheduler import start_scheduler, stop_scheduler

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
logger = logging.getLogger("life_timeline")

SECURITY_HEADERS = {
    "X-Content-Type-Options": "nosniff",
    "X-Frame-Options": "DENY",
    "Referrer-Policy": "same-origin",
    "Permissions-Policy": "camera=(), microphone=(), geolocation=()",
    "Content-Security-Policy": (
        "default-src 'self'; "
        "img-src 'self' data: blob:; "
        "style-src 'self' 'unsafe-inline'; "
        "script-src 'self'; "
        "font-src 'self' data:; "
        "connect-src 'self'; "
        "object-src 'none'; "
        "base-uri 'self'; "
        "form-action 'self'; "
        "frame-ancestors 'none'"
    ),
}


@asynccontextmanager
async def lifespan(_app: FastAPI):
    init_db()
    db = SessionLocal()
    try:
        seed_all(db)
    finally:
        db.close()
    start_scheduler()
    try:
        yield
    finally:
        stop_scheduler()


app = FastAPI(
    title="life-timeline",
    version="1.0.0",
    lifespan=lifespan,
    # 默认不开放接口文档，避免公网暴露时泄露接口结构；需要时在 .env 设置 ENABLE_DOCS=1
    docs_url="/docs" if settings.enable_docs else None,
    redoc_url=None,
    openapi_url="/openapi.json" if settings.enable_docs else None,
)


@app.middleware("http")
async def ip_guard_and_security_headers(request: Request, call_next):
    client_ip = get_client_ip(request)
    if not is_loopback_ip(client_ip):
        db = SessionLocal()
        try:
            if is_ip_blacklisted(db, client_ip):
                return JSONResponse(status_code=403, content={"detail": "该 IP 已被禁止访问，请联系管理员解封"})
        except Exception:  # noqa: BLE001
            logger.exception("IP 黑名单检查失败")
        finally:
            db.close()
    response = await call_next(request)
    for key, value in SECURITY_HEADERS.items():
        response.headers.setdefault(key, value)
    if request.url.scheme == "https" or request.headers.get("x-forwarded-proto", "").lower() == "https":
        response.headers.setdefault("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
    return response


@app.middleware("http")
async def csrf_guard(request: Request, call_next):
    if request.method in {"POST", "PUT", "PATCH", "DELETE"} and request.url.path.startswith("/api"):
        if request.headers.get("x-requested-with") != "life-timeline":
            return JSONResponse(status_code=403, content={"detail": "缺少请求头 X-Requested-With"})
    return await call_next(request)


app.include_router(health.router, prefix="/api")
app.include_router(auth.router, prefix="/api")
app.include_router(categories.router, prefix="/api")
app.include_router(events.router, prefix="/api")
app.include_router(attachments.router, prefix="/api")
app.include_router(timeline.router, prefix="/api")
app.include_router(holidays.router, prefix="/api")
app.include_router(settings_router.router, prefix="/api")
app.include_router(notifications.router, prefix="/api")


@app.get("/{full_path:path}", include_in_schema=False)
def spa_fallback(full_path: str):
    if full_path == "api" or full_path.startswith("api/"):
        raise HTTPException(status_code=404, detail="接口不存在")
    root = settings.static_path
    if root:
        root = root.resolve()
        if full_path:
            candidate = (root / full_path).resolve()
            if (candidate == root or root in candidate.parents) and candidate.is_file():
                return FileResponse(candidate)
        index = root / "index.html"
        if index.is_file():
            return FileResponse(index)
    return JSONResponse(
        status_code=200,
        content={"message": "life-timeline API is running. Frontend is not built yet.", "docs": "/docs"},
    )
