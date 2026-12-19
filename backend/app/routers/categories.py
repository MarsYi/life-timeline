from __future__ import annotations

import uuid

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session as OrmSession

from ..db import get_db
from ..models import Category, Event
from ..schemas import CategoryIn, CategoryUpdate
from ..security import get_current_user
from ..services.event_service import log_change
from ..timeutil import now_local

router = APIRouter(prefix="/categories", tags=["categories"], dependencies=[Depends(get_current_user)])


def _out(c: Category) -> dict:
    return {"id": c.id, "name": c.name, "sort_order": c.sort_order, "is_preset": bool(c.is_preset)}


@router.get("")
def list_categories(db: OrmSession = Depends(get_db)):
    rows = db.query(Category).order_by(Category.sort_order.asc(), Category.created_at.asc()).all()
    return {"items": [_out(c) for c in rows]}


@router.post("", status_code=201)
def create_category(body: CategoryIn, db: OrmSession = Depends(get_db)):
    name = body.name.strip()
    if not name:
        raise HTTPException(status_code=422, detail="分类名称不能为空")
    if db.query(Category).filter(Category.name == name).first():
        raise HTTPException(status_code=409, detail="分类名称已存在")
    now = now_local()
    max_order = db.query(Category).count()
    c = Category(
        id=str(uuid.uuid4()),
        name=name,
        sort_order=body.sort_order if body.sort_order is not None else max_order + 1,
        is_preset=False,
        created_at=now,
        updated_at=now,
    )
    db.add(c)
    db.flush()
    log_change(db, "category", c.id, 1)
    db.commit()
    db.refresh(c)
    return _out(c)


@router.put("/{category_id}")
def update_category(category_id: str, body: CategoryUpdate, db: OrmSession = Depends(get_db)):
    c = db.get(Category, category_id)
    if not c:
        raise HTTPException(status_code=404, detail="分类不存在")
    if body.name is not None:
        name = body.name.strip()
        if not name:
            raise HTTPException(status_code=422, detail="分类名称不能为空")
        dup = db.query(Category).filter(Category.name == name, Category.id != category_id).first()
        if dup:
            raise HTTPException(status_code=409, detail="分类名称已存在")
        c.name = name
    if body.sort_order is not None:
        c.sort_order = body.sort_order
    c.updated_at = now_local()
    log_change(db, "category", c.id, 1)
    db.commit()
    db.refresh(c)
    return _out(c)


@router.delete("/{category_id}")
def delete_category(category_id: str, db: OrmSession = Depends(get_db)):
    c = db.get(Category, category_id)
    if not c:
        raise HTTPException(status_code=404, detail="分类不存在")
    if c.is_preset:
        raise HTTPException(status_code=400, detail="预置分类不可删除，可以改名")
    used = db.query(Event).filter(Event.category_id == category_id, Event.deleted_at.is_(None)).count()
    if used:
        raise HTTPException(status_code=409, detail="该分类下还有事件，不能删除")
    cid = c.id
    db.delete(c)
    log_change(db, "category", cid, 1, "delete")
    db.commit()
    return {"ok": True}
