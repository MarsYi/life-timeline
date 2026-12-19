from datetime import date, datetime
from zoneinfo import ZoneInfo

from .config import settings

TZ = ZoneInfo(settings.timezone_name)


def now_local() -> datetime:
    return datetime.now(TZ).replace(tzinfo=None, microsecond=datetime.now(TZ).microsecond // 1000 * 1000)


def today_local() -> date:
    return datetime.now(TZ).date()


def now_ms() -> int:
    return int(datetime.now(TZ).timestamp() * 1000)
