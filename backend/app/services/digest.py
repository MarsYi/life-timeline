from __future__ import annotations

import json
from datetime import date, timedelta

from sqlalchemy.orm import Session as OrmSession

from ..config import settings
from ..models import Event, Holiday, NotificationLog
from ..seed import get_setting, set_setting
from ..timeutil import now_local, today_local
from .event_rules import effective_due_date, project_event
from .feishu import build_card, send_webhook


def _holiday_segments(db: OrmSession, today: date, remind_days: int) -> list[dict]:
    end = today + timedelta(days=remind_days + 45)
    rows = (
        db.query(Holiday)
        .filter(Holiday.date >= today - timedelta(days=1), Holiday.date <= end)
        .order_by(Holiday.date.asc())
        .all()
    )
    off = [r for r in rows if r.is_off_day]
    segments: list[dict] = []
    for row in off:
        if segments and (row.date - segments[-1]["end"]).days == 1:
            seg = segments[-1]
            seg["end"] = row.date
            if row.name not in seg["names"]:
                seg["names"].append(row.name)
        else:
            segments.append({"start": row.date, "end": row.date, "names": [row.name]})
    out = []
    for seg in segments:
        if seg["start"] > today + timedelta(days=remind_days):
            continue
        if seg["end"] < today:
            continue
        out.append(
            {
                "name": "、".join(seg["names"])[:80],
                "start_date": seg["start"].isoformat(),
                "end_date": seg["end"].isoformat(),
                "days_until": max(0, (seg["start"] - today).days),
            }
        )
    return out


def collect_digest(db: OrmSession, today: date | None = None) -> dict:
    today = today or today_local()
    events = (
        db.query(Event)
        .filter(Event.deleted_at.is_(None), Event.archived.is_(False), Event.mode != "record")
        .order_by(Event.next_due_date.asc(), Event.created_at.asc())
        .all()
    )
    overdue: list[dict] = []
    due_today: list[dict] = []
    upcoming: list[dict] = []
    for ev in events:
        due = project_event(ev, today)
        days = due.days_until if due.days_until is not None else 0
        item = {
            "id": ev.id,
            "title": ev.title,
            "category_name": ev.category.name if ev.category else "",
            "next_due_date": effective_due_date(ev, today).isoformat(),
            "days": days,
            "lead_days": ev.lead_days,
        }
        if due.bucket == "overdue":
            item["overdue_days"] = -days
            overdue.append(item)
        elif due.bucket == "today":
            due_today.append(item)
        elif due.bucket == "upcoming":
            upcoming.append(item)
    try:
        remind_days = int(get_setting(db, "holiday_remind_days", "7") or 7)
    except ValueError:
        remind_days = 7
    holidays = _holiday_segments(db, today, remind_days)
    has_content = bool(overdue or due_today or upcoming or holidays)
    return {
        "today": today.isoformat(),
        "has_content": has_content,
        "overdue": overdue,
        "today_due": due_today,
        "upcoming": upcoming,
        "holidays": holidays,
    }


def _format_event(it: dict, mode: str) -> str:
    title = it["title"]
    cat = f" · {it['category_name']}" if it.get("category_name") else ""
    if mode == "overdue":
        return f"- {it['next_due_date']}（已逾期 {it['overdue_days']} 天） {title}{cat}"
    if mode == "today":
        return f"- {it['next_due_date']}（今天） {title}{cat}"
    return f"- {it['next_due_date']}（还有 {it['days']} 天） {title}{cat}"


def digest_card(digest: dict, public_url: str = "") -> dict:
    today = date.fromisoformat(digest["today"])
    sections = []
    if digest["today_due"]:
        sections.append({"name": "今日到期", "lines": [_format_event(i, "today") for i in digest["today_due"]]})
    if digest["upcoming"]:
        sections.append({"name": "即将到期", "lines": [_format_event(i, "upcoming") for i in digest["upcoming"]]})
    if digest["overdue"]:
        sections.append({"name": "已逾期", "lines": [_format_event(i, "overdue") for i in digest["overdue"]]})
    if digest["holidays"]:
        lines = []
        for h in digest["holidays"]:
            when = "今天开始" if h["days_until"] == 0 else f"还有 {h['days_until']} 天"
            span = h["start_date"] if h["start_date"] == h["end_date"] else f"{h['start_date']} ~ {h['end_date']}"
            lines.append(f"- {h['name']} {span}（{when}）")
        sections.append({"name": "临近节假日", "lines": lines})
    title = f"人生时间线 · {today.month}月{today.day}日 提醒"
    return build_card(title, sections, template="blue", public_url=public_url)


def sample_card(public_url: str = "") -> dict:
    sections = [
        {"name": "测试消息", "lines": ["- 飞书机器人配置成功，后续每天 09:00 会在这里收到提醒汇总（未发出时 11:30 / 18:00 自动补发）。"]},
        {"name": "示例", "lines": ["- 今日到期：爸爸生日（农历八月十五）", "- 即将到期：车辆保养（还有 5 天）"]},
    ]
    return build_card("人生时间线 · 测试消息", sections, template="turquoise", public_url=public_url)


def _config(db: OrmSession) -> tuple[str, str, bool]:
    webhook = get_setting(db, "feishu_webhook", "").strip()
    secret = get_setting(db, "feishu_secret", "").strip()
    enabled = get_setting(db, "feishu_enabled", "0") == "1"
    return webhook, secret, enabled


def _get_or_create_log(db: OrmSession, biz_date: date, ntype: str) -> NotificationLog:
    row = db.query(NotificationLog).filter(NotificationLog.biz_date == biz_date, NotificationLog.type == ntype).first()
    if row:
        return row
    now = now_local()
    row = NotificationLog(
        type=ntype,
        biz_date=biz_date,
        payload="",
        status="pending",
        error="",
        attempts=0,
        sent_at=None,
        created_at=now,
        updated_at=now,
    )
    db.add(row)
    try:
        db.commit()
    except Exception:
        db.rollback()
        row = db.query(NotificationLog).filter(NotificationLog.biz_date == biz_date, NotificationLog.type == ntype).first()
    return row


def send_daily_digest(db: OrmSession, today: date | None = None, *, force: bool = False) -> dict:
    today = today or today_local()
    webhook, secret, enabled = _config(db)
    if not webhook or not enabled:
        return {"status": "disabled", "message": "飞书通知未启用或未配置 webhook"}
    row = _get_or_create_log(db, today, "daily_digest")
    if row.status == "success":
        return {"status": "already_sent", "message": "今日汇总已发送，不重复发送", "log_id": row.id}
    if row.status == "skipped" and not force:
        return {"status": "already_skipped", "message": "今日无内容，已跳过", "log_id": row.id}
    digest = collect_digest(db, today)
    payload = digest_card(digest, settings.public_url)
    row.payload = json.dumps(payload, ensure_ascii=False)
    row.status = "pending"
    row.updated_at = now_local()
    db.commit()
    if not digest["has_content"]:
        row.status = "skipped"
        row.sent_at = now_local()
        row.updated_at = now_local()
        db.commit()
        return {"status": "skipped", "message": "今日无内容，不发送", "log_id": row.id}
    # 每次触发只尝试发送 1 次；失败后保留 failed 状态，由下一个时间点（11:30 / 18:00）
    # 的触发或手动「立即执行今日汇总」再试；当天三次都未成功则不再发送。
    row.attempts += 1
    row.updated_at = now_local()
    db.commit()
    try:
        send_webhook(webhook, payload, secret)
        row.status = "success"
        row.error = ""
        row.sent_at = now_local()
        row.updated_at = now_local()
        db.commit()
        return {"status": "success", "message": "发送成功", "log_id": row.id, "attempts": row.attempts}
    except Exception as exc:  # noqa: BLE001
        last_error = str(exc)[:1000]
        row.status = "failed"
        row.error = last_error
        row.updated_at = now_local()
        db.commit()
        return {"status": "failed", "message": last_error, "log_id": row.id, "attempts": row.attempts}


def send_test(db: OrmSession) -> dict:
    webhook, secret, _enabled = _config(db)
    if not webhook:
        return {"ok": False, "message": "请先填写并保存飞书 webhook"}
    today = today_local()
    row = _get_or_create_log(db, today, "test")
    payload = sample_card(settings.public_url)
    row.payload = json.dumps(payload, ensure_ascii=False)
    row.status = "pending"
    row.error = ""
    row.updated_at = now_local()
    db.commit()
    last_error = ""
    for _ in range(3):
        row.attempts += 1
        row.updated_at = now_local()
        db.commit()
        try:
            result = send_webhook(webhook, payload, secret)
            row.status = "success"
            row.error = ""
            row.sent_at = now_local()
            row.updated_at = now_local()
            db.commit()
            return {"ok": True, "message": "测试消息已发送", "log_id": row.id, "feishu": result}
        except Exception as exc:  # noqa: BLE001
            last_error = str(exc)[:1000]
            row.error = last_error
            row.updated_at = now_local()
            db.commit()
    row.status = "failed"
    row.updated_at = now_local()
    db.commit()
    return {"ok": False, "message": last_error, "log_id": row.id}
