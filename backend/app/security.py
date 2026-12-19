from __future__ import annotations

import hashlib
import ipaddress
import secrets
import threading
import time
import uuid
from datetime import timedelta
from functools import lru_cache

import bcrypt
from fastapi import Depends, HTTPException, Request, status
from sqlalchemy import delete
from sqlalchemy.orm import Session as OrmSession

from .config import settings
from .db import get_db
from .models import IpBlacklist, Session as DbSession, User
from .timeutil import now_local

SESSION_COOKIE = "lt_session"


def hash_password(password: str) -> str:
    return bcrypt.hashpw(password.encode("utf-8")[:72], bcrypt.gensalt()).decode("utf-8")


def verify_password(password: str, password_hash: str) -> bool:
    try:
        return bcrypt.checkpw(password.encode("utf-8")[:72], password_hash.encode("utf-8"))
    except Exception:
        return False


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


@lru_cache(maxsize=1)
def _trusted_proxy_networks() -> tuple:
    nets = []
    for part in (settings.trusted_proxies or "").split(","):
        part = part.strip()
        if not part:
            continue
        try:
            nets.append(ipaddress.ip_network(part, strict=False))
        except ValueError:
            continue
    return tuple(nets)


def _parse_ip(value: str):
    try:
        addr = ipaddress.ip_address((value or "").strip())
    except ValueError:
        return None
    mapped = getattr(addr, "ipv4_mapped", None)
    return mapped or addr


def is_trusted_proxy(value: str) -> bool:
    addr = _parse_ip(value)
    if addr is None:
        return False
    return any(addr in net for net in _trusted_proxy_networks())


def get_client_ip(request: Request) -> str:
    """返回真实客户端 IP。

    只有 TCP 对端在可信代理列表里时才解析 X-Forwarded-For（从右往左取第一个
    非可信地址），否则直接使用 TCP 对端地址，避免外部伪造请求头绕过限速/黑名单。
    """
    peer = request.client.host if request.client and request.client.host else "unknown"
    if not is_trusted_proxy(peer):
        return peer
    forwarded = request.headers.get("x-forwarded-for", "")
    for candidate in reversed([p.strip() for p in forwarded.split(",") if p.strip()]):
        addr = _parse_ip(candidate)
        if addr is None:
            continue
        if is_trusted_proxy(str(addr)):
            continue
        return str(addr)
    return peer


def is_loopback_ip(ip: str) -> bool:
    addr = _parse_ip(ip)
    return bool(addr and addr.is_loopback)


def is_ip_blacklisted(db: OrmSession, ip: str) -> bool:
    if not ip or is_loopback_ip(ip):
        return False
    row = db.get(IpBlacklist, ip)
    if not row:
        return False
    if row.expires_at and row.expires_at <= now_local():
        db.delete(row)
        db.commit()
        return False
    return True


def blacklist_ip(db: OrmSession, ip: str, reason: str = "") -> None:
    """将 IP 永久加入黑名单；回环地址永不封禁（避免破坏容器健康检查/本机开发）。"""
    if not ip or is_loopback_ip(ip) or ip == "unknown":
        return
    if db.get(IpBlacklist, ip):
        return
    db.add(IpBlacklist(ip=ip, reason=reason[:191], created_at=now_local(), expires_at=None))
    db.commit()


def unblacklist_ip(db: OrmSession, ip: str) -> bool:
    row = db.get(IpBlacklist, ip)
    if not row:
        return False
    db.delete(row)
    db.commit()
    return True


def create_session(db: OrmSession, user: User, request: Request) -> tuple[str, DbSession]:
    token = secrets.token_urlsafe(32)
    now = now_local()
    row = DbSession(
        id=str(uuid.uuid4()),
        token_hash=hash_token(token),
        user_id=user.id,
        user_agent=(request.headers.get("user-agent") or "")[:255],
        ip=get_client_ip(request)[:64],
        expires_at=now + timedelta(days=settings.session_days),
        last_seen_at=now,
        created_at=now,
    )
    db.add(row)
    db.commit()
    return token, row


def get_session_token(request: Request) -> str | None:
    return request.cookies.get(SESSION_COOKIE)


def get_current_user(request: Request, db: OrmSession = Depends(get_db)) -> User:
    token = get_session_token(request)
    if not token:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="未登录")
    row = (
        db.query(DbSession)
        .filter(DbSession.token_hash == hash_token(token))
        .first()
    )
    if not row:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="登录已失效")
    if row.expires_at < now_local():
        db.delete(row)
        db.commit()
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="登录已过期")
    user = db.get(User, row.user_id)
    if not user:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="账号不存在")
    request.state.session_id = row.id
    return user


def delete_session_by_token(db: OrmSession, token: str | None) -> None:
    if not token:
        return
    db.execute(delete(DbSession).where(DbSession.token_hash == hash_token(token)))
    db.commit()


def purge_expired_sessions(db: OrmSession) -> None:
    db.execute(delete(DbSession).where(DbSession.expires_at < now_local()))
    db.commit()


class LoginLimiter:
    """进程内登录失败限速（单 worker）。"""

    def __init__(self):
        self._lock = threading.Lock()
        self._failures: dict[str, list[float]] = {}

    def _prune(self, key: str, now: float) -> list[float]:
        window = settings.login_window_seconds
        items = [t for t in self._failures.get(key, []) if now - t < window]
        if items:
            self._failures[key] = items
        else:
            self._failures.pop(key, None)
        return items

    def retry_after(self, key: str) -> int:
        now = time.time()
        with self._lock:
            items = self._prune(key, now)
            if len(items) < settings.login_max_failures:
                return 0
            oldest = items[0]
            return max(1, int(settings.login_window_seconds - (now - oldest)))

    def record_failure(self, key: str) -> None:
        now = time.time()
        with self._lock:
            items = self._prune(key, now)
            items.append(now)
            self._failures[key] = items

    def reset(self, key: str) -> None:
        with self._lock:
            self._failures.pop(key, None)


login_limiter = LoginLimiter()
