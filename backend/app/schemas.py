from __future__ import annotations

from datetime import date, datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

RepeatUnit = Literal["none", "day", "month", "year"]
RepeatMode = Literal["fixed_schedule", "after_completion"]
CalendarType = Literal["solar", "lunar"]
EventMode = Literal["reminder", "record"]


class LoginIn(BaseModel):
    username: str | None = None
    password: str


class PasswordIn(BaseModel):
    old_password: str
    new_password: str = Field(min_length=6, max_length=72)


class CategoryIn(BaseModel):
    name: str = Field(min_length=1, max_length=50)
    sort_order: int | None = None


class CategoryUpdate(BaseModel):
    name: str | None = Field(default=None, min_length=1, max_length=50)
    sort_order: int | None = None


class EventBase(BaseModel):
    title: str = Field(min_length=1, max_length=191)
    category_id: str
    mode: EventMode = "reminder"
    calendar_type: CalendarType = "solar"
    lunar_month: int | None = Field(default=None, ge=1, le=12)
    lunar_day: int | None = Field(default=None, ge=1, le=30)
    lunar_is_leap: bool = False
    next_due_date: date | None = None
    purchased_on: date | None = None
    repeat_unit: RepeatUnit = "none"
    repeat_interval: int = Field(default=1, ge=1, le=999)
    repeat_mode: RepeatMode = "fixed_schedule"
    lead_days: int | None = Field(default=None, ge=0, le=365)
    note: str = ""


class EventCreate(EventBase):
    pass


class EventUpdate(BaseModel):
    title: str | None = Field(default=None, min_length=1, max_length=191)
    category_id: str | None = None
    mode: EventMode | None = None
    calendar_type: CalendarType | None = None
    lunar_month: int | None = Field(default=None, ge=1, le=12)
    lunar_day: int | None = Field(default=None, ge=1, le=30)
    lunar_is_leap: bool | None = None
    next_due_date: date | None = None
    purchased_on: date | None = None
    repeat_unit: RepeatUnit | None = None
    repeat_interval: int | None = Field(default=None, ge=1, le=999)
    repeat_mode: RepeatMode | None = None
    lead_days: int | None = Field(default=None, ge=0, le=365)
    note: str | None = None
    archived: bool | None = None


class CompleteIn(BaseModel):
    done_on: date | None = None
    note: str = ""


class SettingsIn(BaseModel):
    webhook_url: str | None = None
    secret: str | None = None
    enabled: bool | None = None
    holiday_remind_days: int | None = Field(default=None, ge=0, le=60)
    default_lead_days: int | None = Field(default=None, ge=0, le=365)


class HolidayImportIn(BaseModel):
    raw_json: str = ""


class TrashRestoreIn(BaseModel):
    event_id: str | None = None
