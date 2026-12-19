from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from sqlalchemy.orm import Session as OrmSession

from ..config import settings
from ..db import get_db
from ..models import User
from ..schemas import LoginIn, PasswordIn
from ..security import (
    SESSION_COOKIE,
    create_session,
    get_client_ip,
    get_current_user,
    get_session_token,
    hash_password,
    verify_password,
)
from ..services.login_guard import LoginGuardError, login_guard
from ..timeutil import now_local

router = APIRouter(prefix="/auth", tags=["auth"])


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
    try:
        user = login_guard.login(db, get_client_ip(request), body.password, body.username)
    except LoginGuardError as exc:
        raise HTTPException(status_code=exc.status_code, detail=exc.detail) from exc
    token, _session = create_session(db, user, request)
    _set_cookie(response, token)
    return {"user": _user_out(user)}


@router.post("/logout")
def logout(request: Request, response: Response, db: OrmSession = Depends(get_db), user: User = Depends(get_current_user)):
    login_guard.logout(db, get_session_token(request))
    response.delete_cookie(SESSION_COOKIE, path="/")
    return {"ok": True}


@router.post("/logout-all")
def logout_all(response: Response, db: OrmSession = Depends(get_db), user: User = Depends(get_current_user)):
    login_guard.revoke_sessions(db, user.id)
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
    login_guard.revoke_sessions(db, user.id, keep_session_id=current_sid)
    return {"ok": True, "message": "密码已修改"}
