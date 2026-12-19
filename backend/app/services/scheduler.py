from __future__ import annotations

import logging
from datetime import datetime, timedelta

from apscheduler.schedulers.background import BackgroundScheduler
from apscheduler.triggers.cron import CronTrigger

from ..config import settings
from ..db import SessionLocal
from ..seed import get_setting
from ..timeutil import TZ, now_local
from .attachment_service import sweep_attachments
from .digest import send_daily_digest
from .holiday_sync import sync_holidays

logger = logging.getLogger("life_timeline.scheduler")
_scheduler: BackgroundScheduler | None = None

# 每日三次提醒触发：09:00 正常发送；未成功（错过/失败）则 11:30、18:00 各补一次。
# 同一天只发一条汇总，成功一次后后续触发自动跳过；三次都没成功则当天放弃，不跨天补发。
DIGEST_TRIGGERS = ((9, 0, "0900"), (11, 30, "1130"), (18, 0, "1800"))


def _job_daily_digest() -> None:
    db = SessionLocal()
    try:
        result = send_daily_digest(db)
        logger.info("daily digest: %s", result)
    except Exception:
        logger.exception("daily digest job failed")
    finally:
        db.close()


def _job_sync_holidays() -> None:
    db = SessionLocal()
    try:
        result = sync_holidays(db)
        logger.info("holiday sync: %s", result)
    except Exception:
        logger.exception("holiday sync job failed")
    finally:
        db.close()


def _job_attachment_sweep() -> None:
    db = SessionLocal()
    try:
        result = sweep_attachments(db)
        logger.info("attachment sweep: %s", result)
    except Exception:
        logger.exception("attachment sweep job failed")
    finally:
        db.close()


def start_scheduler() -> BackgroundScheduler | None:
    global _scheduler
    if not settings.scheduler_enabled:
        return None
    if _scheduler and _scheduler.running:
        return _scheduler
    tz = TZ
    sched = BackgroundScheduler(timezone=tz, daemon=True)
    for hour, minute, suffix in DIGEST_TRIGGERS:
        sched.add_job(
            _job_daily_digest,
            CronTrigger(hour=hour, minute=minute, timezone=tz),
            id=f"daily_digest_{suffix}",
            replace_existing=True,
            max_instances=1,
            coalesce=True,
        )
    sched.add_job(
        _job_attachment_sweep,
        CronTrigger(hour=3, minute=0, timezone=tz),
        id="attachment_sweep",
        replace_existing=True,
        max_instances=1,
        coalesce=True,
    )
    sched.add_job(
        _job_sync_holidays,
        CronTrigger(day_of_week="mon", hour=3, minute=30, timezone=tz),
        id="sync_holidays",
        replace_existing=True,
        max_instances=1,
        coalesce=True,
    )
    db = SessionLocal()
    try:
        never_synced = not get_setting(db, "holiday_last_sync", "")
    finally:
        db.close()
    boot = datetime.now(tz)
    if never_synced:
        sched.add_job(_job_sync_holidays, "date", run_date=boot + timedelta(seconds=5), id="sync_holidays_boot", replace_existing=True)
    # 启动时补做一次回收站扫描（清理停机期间到期的附件、补齐遗漏的孤儿附件）
    sched.add_job(_job_attachment_sweep, "date", run_date=boot + timedelta(seconds=8), id="attachment_sweep_boot", replace_existing=True)
    sched.start()
    _scheduler = sched
    logger.info(
        "scheduler started (daily digest 09:00 / 11:30 / 18:00, attachment sweep 03:00, holidays Mon 03:30, now=%s)",
        now_local().isoformat(timespec="seconds"),
    )
    return sched


def stop_scheduler() -> None:
    global _scheduler
    if _scheduler:
        try:
            _scheduler.shutdown(wait=False)
        except Exception:
            pass
        _scheduler = None


def scheduler_status() -> dict:
    if not _scheduler:
        return {"running": False, "jobs": []}
    return {
        "running": _scheduler.running,
        "jobs": [{"id": j.id, "next_run": j.next_run_time.isoformat() if j.next_run_time else None} for j in _scheduler.get_jobs()],
    }
