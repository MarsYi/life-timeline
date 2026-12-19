"""登录守卫：统一拥有登录限速、IP 黑名单与会话吊销规则。

路由与全局中间件只作为薄 adapter 调用本模块；限速器状态可通过构造参数注入。
"""
from __future__ import annotations

import threading
import time

from sqlalchemy import delete
from sqlalchemy.orm import Session as OrmSession

from ..config import settings
from ..db import SessionLocal
from ..models import IpBlacklist, Session as DbSession, User
from ..security import get_client_ip, hash_token, is_loopback_ip, verify_password
from ..timeutil import now_local


class LoginGuardError(Exception):
    def __init__(self, detail: str, *, status_code: int):
        super().__init__(detail)
        self.detail = detail
        self.status_code = status_code


class LoginLimiter:
    """进程内登录失败限速（单 worker）。"""

    def __init__(self, window_seconds: int | None = None, max_failures: int | None = None, now_fn=time.time):
        self._lock = threading.Lock()
        self._failures: dict[str, list[float]] = {}
        self._window = window_seconds
        self._max_failures = max_failures
        self._now = now_fn

    @property
    def window_seconds(self) -> int:
        return self._window if self._window is not None else settings.login_window_seconds

    @property
    def max_failures(self) -> int:
        return self._max_failures if self._max_failures is not None else settings.login_max_failures

    def _prune(self, key: str, now: float) -> list[float]:
        window = self.window_seconds
        items = [t for t in self._failures.get(key, []) if now - t < window]
        if items:
            self._failures[key] = items
        else:
            self._failures.pop(key, None)
        return items

    def retry_after(self, key: str) -> int:
        now = self._now()
        with self._lock:
            items = self._prune(key, now)
            if len(items) < self.max_failures:
                return 0
            oldest = items[0]
            return max(1, int(self.window_seconds - (now - oldest)))

    def record_failure(self, key: str) -> None:
        now = self._now()
        with self._lock:
            items = self._prune(key, now)
            items.append(now)
            self._failures[key] = items

    def reset(self, key: str) -> None:
        with self._lock:
            self._failures.pop(key, None)

    def clear(self) -> None:
        with self._lock:
            self._failures.clear()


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


class LoginGuard:
    def __init__(self, limiter: LoginLimiter | None = None):
        self.limiter = limiter or LoginLimiter()

    def _key(self, ip: str) -> str:
        return f"login:{ip}"

    def clear(self) -> None:
        self.limiter.clear()

    def is_request_blocked(self, request) -> bool:
        ip = get_client_ip(request)
        if is_loopback_ip(ip):
            return False
        db = SessionLocal()
        try:
            return is_ip_blacklisted(db, ip)
        finally:
            db.close()

    def login(self, db: OrmSession, ip: str, password: str, username: str | None = None) -> User:
        if is_ip_blacklisted(db, ip):
            raise LoginGuardError("该 IP 已被禁止访问，请联系管理员解封", status_code=403)
        key = self._key(ip)
        retry = self.limiter.retry_after(key)
        if retry > 0:
            raise LoginGuardError(f"登录失败次数过多，请 {retry} 秒后再试", status_code=429)
        resolved = self._resolve_user(db, username)
        if not resolved or not verify_password(password, resolved.password_hash):
            self.limiter.record_failure(key)
            retry = self.limiter.retry_after(key)
            if retry > 0:
                blacklist_ip(db, ip, reason="登录失败次数过多")
                raise LoginGuardError("登录失败次数过多，该 IP 已被加入黑名单", status_code=403)
            raise LoginGuardError("密码错误", status_code=401)
        self.limiter.reset(key)
        return resolved

    @staticmethod
    def _resolve_user(db: OrmSession, username: str | None) -> User | None:
        if username:
            return db.query(User).filter(User.username == username.strip()).first()
        user = db.query(User).order_by(User.id.asc()).first()
        if not user:
            user = db.query(User).filter(User.username == (settings.app_username or "admin")).first()
        return user

    def logout(self, db: OrmSession, token: str | None) -> None:
        if not token:
            return
        db.execute(delete(DbSession).where(DbSession.token_hash == hash_token(token)))
        db.commit()

    def revoke_sessions(self, db: OrmSession, user_id: int, keep_session_id: str | None = None) -> None:
        """吊销用户会话；传入 keep_session_id 时保留当前会话。"""
        query = delete(DbSession).where(DbSession.user_id == user_id)
        if keep_session_id:
            query = query.where(DbSession.id != keep_session_id)
        db.execute(query)
        db.commit()


login_guard = LoginGuard()
