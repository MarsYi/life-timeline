from datetime import date, datetime
from decimal import Decimal

from sqlalchemy import (
    BigInteger,
    Boolean,
    Date,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    Numeric,
    SmallInteger,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.dialects import mysql
from sqlalchemy.orm import Mapped, mapped_column, relationship

from .db import Base

MYSQL_TABLE = {"mysql_engine": "InnoDB", "mysql_charset": "utf8mb4", "mysql_collate": "utf8mb4_general_ci"}
DT = DateTime().with_variant(mysql.DATETIME(fsp=3), "mysql")
BIGINT_PK = BigInteger().with_variant(Integer(), "sqlite")


class User(Base):
    __tablename__ = "users"
    __table_args__ = MYSQL_TABLE

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    username: Mapped[str] = mapped_column(String(64), unique=True, nullable=False)
    password_hash: Mapped[str] = mapped_column(String(255), nullable=False)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DT, nullable=False)


class Session(Base):
    __tablename__ = "sessions"
    __table_args__ = MYSQL_TABLE

    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True, nullable=False, index=True)
    user_id: Mapped[int] = mapped_column(Integer, ForeignKey("users.id"), nullable=False)
    user_agent: Mapped[str | None] = mapped_column(String(255))
    ip: Mapped[str | None] = mapped_column(String(64))
    expires_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    last_seen_at: Mapped[datetime | None] = mapped_column(DT)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)


class Category(Base):
    __tablename__ = "categories"
    __table_args__ = MYSQL_TABLE

    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    name: Mapped[str] = mapped_column(String(50), unique=True, nullable=False)
    sort_order: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    is_preset: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DT, nullable=False)


class Event(Base):
    __tablename__ = "events"
    __table_args__ = (
        Index("ix_events_next_due", "next_due_date"),
        Index("ix_events_category", "category_id"),
        MYSQL_TABLE,
    )

    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    title: Mapped[str] = mapped_column(String(191), nullable=False)
    category_id: Mapped[str] = mapped_column(String(36), ForeignKey("categories.id"), nullable=False)
    calendar_type: Mapped[str] = mapped_column(String(10), default="solar", nullable=False)
    mode: Mapped[str] = mapped_column(String(16), default="reminder", nullable=False)
    lunar_month: Mapped[int | None] = mapped_column(SmallInteger)
    lunar_day: Mapped[int | None] = mapped_column(SmallInteger)
    lunar_is_leap: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    next_due_date: Mapped[date] = mapped_column(Date, nullable=False)
    purchased_on: Mapped[date | None] = mapped_column(Date)
    repeat_unit: Mapped[str] = mapped_column(String(10), default="none", nullable=False)
    repeat_interval: Mapped[int] = mapped_column(Integer, default=1, nullable=False)
    repeat_mode: Mapped[str] = mapped_column(String(20), default="fixed_schedule", nullable=False)
    anchor_month: Mapped[int | None] = mapped_column(SmallInteger)
    anchor_day: Mapped[int | None] = mapped_column(SmallInteger)
    lead_days: Mapped[int] = mapped_column(Integer, default=7, nullable=False)
    note: Mapped[str] = mapped_column(Text, default="", nullable=False)
    archived: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    last_completed_at: Mapped[datetime | None] = mapped_column(DT)
    rev: Mapped[int] = mapped_column(Integer, default=1, nullable=False)
    edited_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    deleted_at: Mapped[datetime | None] = mapped_column(DT)

    category: Mapped[Category] = relationship("Category", lazy="joined")
    logs: Mapped[list["EventLog"]] = relationship("EventLog", back_populates="event", order_by="EventLog.happened_at.desc()")
    attachments: Mapped[list["EventAttachment"]] = relationship(
        "EventAttachment", back_populates="event", order_by="EventAttachment.sort_order"
    )


class EventLog(Base):
    __tablename__ = "event_logs"
    __table_args__ = (Index("ix_event_logs_event", "event_id"), MYSQL_TABLE)

    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    event_id: Mapped[str] = mapped_column(String(36), ForeignKey("events.id"), nullable=False)
    action: Mapped[str] = mapped_column(String(20), default="complete", nullable=False)
    happened_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    from_due_date: Mapped[date | None] = mapped_column(Date)
    to_due_date: Mapped[date | None] = mapped_column(Date)
    note: Mapped[str] = mapped_column(Text, default="", nullable=False)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)

    event: Mapped[Event] = relationship("Event", back_populates="logs")


class EventAttachment(Base):
    __tablename__ = "event_attachments"
    __table_args__ = (Index("ix_event_attachments_event", "event_id"), MYSQL_TABLE)

    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    event_id: Mapped[str] = mapped_column(String(36), ForeignKey("events.id"), nullable=False)
    sort_order: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    sha256: Mapped[str] = mapped_column(String(64), nullable=False)
    mime: Mapped[str] = mapped_column(String(50), nullable=False)
    size_bytes: Mapped[int] = mapped_column(Integer, nullable=False)
    width: Mapped[int | None] = mapped_column(Integer)
    height: Mapped[int | None] = mapped_column(Integer)
    file_path: Mapped[str] = mapped_column(String(255), nullable=False)
    thumb_path: Mapped[str] = mapped_column(String(255), nullable=False)
    uploaded: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    deleted_at: Mapped[datetime | None] = mapped_column(DT)

    event: Mapped[Event] = relationship("Event", back_populates="attachments")


class Holiday(Base):
    __tablename__ = "holidays"
    __table_args__ = MYSQL_TABLE

    date: Mapped[date] = mapped_column(Date, primary_key=True)
    name: Mapped[str] = mapped_column(String(100), nullable=False)
    is_off_day: Mapped[bool] = mapped_column(Boolean, nullable=False)
    year: Mapped[int] = mapped_column(SmallInteger, nullable=False, index=True)


class HolidaySyncLog(Base):
    __tablename__ = "holiday_sync_logs"
    __table_args__ = MYSQL_TABLE

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    year: Mapped[int] = mapped_column(SmallInteger, nullable=False)
    status: Mapped[str] = mapped_column(String(20), nullable=False)
    message: Mapped[str] = mapped_column(Text, default="", nullable=False)
    fetched_at: Mapped[datetime] = mapped_column(DT, nullable=False)


class AppSetting(Base):
    __tablename__ = "app_settings"
    __table_args__ = MYSQL_TABLE

    k: Mapped[str] = mapped_column(String(191), primary_key=True)
    v: Mapped[str] = mapped_column(Text, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DT, nullable=False)


class NotificationLog(Base):
    __tablename__ = "notification_logs"
    __table_args__ = (UniqueConstraint("biz_date", "type", name="uq_notify_biz_type"), MYSQL_TABLE)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    type: Mapped[str] = mapped_column(String(20), nullable=False)
    biz_date: Mapped[date] = mapped_column(Date, nullable=False)
    payload: Mapped[str] = mapped_column(Text, default="", nullable=False)
    status: Mapped[str] = mapped_column(String(20), nullable=False)
    error: Mapped[str] = mapped_column(Text, default="", nullable=False)
    attempts: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    sent_at: Mapped[datetime | None] = mapped_column(DT)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DT, nullable=False)


class IpBlacklist(Base):
    __tablename__ = "ip_blacklist"
    __table_args__ = MYSQL_TABLE

    ip: Mapped[str] = mapped_column(String(64), primary_key=True)
    reason: Mapped[str] = mapped_column(String(191), default="", nullable=False)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    expires_at: Mapped[datetime | None] = mapped_column(DT)


class ChangeLog(Base):
    __tablename__ = "change_log"
    __table_args__ = (Index("ix_change_entity", "entity_type", "entity_id"), MYSQL_TABLE)

    seq: Mapped[int] = mapped_column(BIGINT_PK, primary_key=True, autoincrement=True)
    entity_type: Mapped[str] = mapped_column(String(30), nullable=False)
    entity_id: Mapped[str] = mapped_column(String(36), nullable=False)
    rev: Mapped[int] = mapped_column(Integer, nullable=False)
    op: Mapped[str] = mapped_column(String(10), nullable=False)
    changed_at: Mapped[datetime] = mapped_column(DT, nullable=False)


class SyncOp(Base):
    __tablename__ = "sync_ops"
    __table_args__ = MYSQL_TABLE

    op_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    device_id: Mapped[str | None] = mapped_column(String(36))
    result_json: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)


class Device(Base):
    __tablename__ = "devices"
    __table_args__ = MYSQL_TABLE

    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    name: Mapped[str] = mapped_column(String(100), nullable=False)
    token_hash: Mapped[str] = mapped_column(String(64), nullable=False, index=True)
    created_at: Mapped[datetime] = mapped_column(DT, nullable=False)
    last_sync_at: Mapped[datetime | None] = mapped_column(DT)
    revoked_at: Mapped[datetime | None] = mapped_column(DT)
