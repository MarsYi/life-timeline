from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from sqlalchemy import delete
from sqlalchemy.orm import Session as OrmSession

from ..config import settings
from ..db import get_db
from ..models import Session as DbSession, User
from ..schemas import LoginIn, PasswordIn
from ..security import (
    SESSION_COOKIE,
    blacklist_ip,
    create_session,
    delete_session_by_token,
    get_client_ip,
    get_current_user,
    get_session_token,
    hash_password,
    hash_token,
    is_ip_blacklisted,
    login_limiter,
    verify_password,
)
from ..timeutil import now_local

router = APIRouter(prefix="/auth", tags=["auth"])


def _client_key(request: Request) -> str:
    return f"login:{get_client_ip(request)}"


def _set_cookie(response: Response, token: str) -> None:
    response.set_cookie(
        key=SESSION_COOKIE,
        value=token,
        max_age=settings.session_days * 86400,
        httponly=True,
        secure=settings.cookie_secure,
        samesite="lax",
        path="/",
    )


def _user_out(user: User) -> dict:
    return {"id": user.id, "username": user.username}


@router.post("/login")
def login(body: LoginIn, request: Request, response: Response, db: OrmSession = Depends(get_db)):
    ip = get_client_ip(request)
    if is_ip_blacklisted(db, ip):
        raise HTTPException(status_code=403, detail="该 IP 已被禁止访问，请联系管理员解封")
    key = _client_key(request)
    retry = login_limiter.retry_after(key)
    if retry > 0:
        raise HTTPException(status_code=429, detail=f"登录失败次数过多，请 {retry} 秒后再试")
    username = (body.username or settings.app_username or "admin").strip()
    user = db.query(User).filter(User.username == username).first() if body.username else db.query(User).order_by(User.id.asc()).first()
    if not user and not body.username:
        user = db.query(User).filter(User.username == (settings.app_username or "admin")).first()
    if not user or not verify_password(body.password, user.password_hash):
        login_limiter.record_failure(key)
        retry = login_limiter.retry_after(key)
        if retry > 0:
            # 窗口内失败次数达到阈值：把该 IP 加入永久黑名单
            blacklist_ip(db, ip, reason="登录失败次数过多")
            raise HTTPException(status_code=403, detail="登录失败次数过多，该 IP 已被加入黑名单")
        raise HTTPException(status_code=401, detail="密码错误")
    login_limiter.reset(key)
    token, _session = create_session(db, user, request)
    _set_cookie(response, token)
    return {"user": _user_out(user)}


@router.post("/logout")
def logout(request: Request, response: Response, db: OrmSession = Depends(get_db), user: User = Depends(get_current_user)):
    delete_session_by_token(db, get_session_token(request))
    response.delete_cookie(SESSION_COOKIE, path="/")
    return {"ok": True}


@router.post("/logout-all")
def logout_all(response: Response, db: OrmSession = Depends(get_db), user: User = Depends(get_current_user)):
    db.execute(delete(DbSession).where(DbSession.user_id == user.id))
    db.commit()
    response.delete_cookie(SESSION_COOKIE, path="/")
    return {"ok": True}


@router.get("/me")
def me(user: User = Depends(get_current_user)):
    return {"user": _user_out(user)}


@router.put("/password")
def change_password(
    body: PasswordIn,
    request: Request,
    db: OrmSession = Depends(get_db),
    user: User = Depends(get_current_user),
):
    if not verify_password(body.old_password, user.password_hash):
        raise HTTPException(status_code=400, detail="原密码不正确")
    user.password_hash = hash_password(body.new_password)
    user.updated_at = now_local()
    current_sid = getattr(request.state, "session_id", None)
    q = delete(DbSession).where(DbSession.user_id == user.id)
    if current_sid:
        q = delete(DbSession).where(DbSession.user_id == user.id, DbSession.id != current_sid)
    db.execute(q)
    db.commit()
    return {"ok": True, "message": "密码已修改"}
