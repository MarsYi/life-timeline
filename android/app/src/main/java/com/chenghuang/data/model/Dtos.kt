package com.chenghuang.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class User(val id: String, val username: String)

@Serializable
data class UserEnvelope(val user: User)

@Serializable
data class LoginRequest(val username: String? = null, val password: String)

@Serializable
data class ChangePasswordRequest(
    @SerialName("old_password") val oldPassword: String,
    @SerialName("new_password") val newPassword: String,
)

@Serializable
data class SimpleResponse(val ok: Boolean = false, val message: String? = null)

@Serializable
data class Category(
    val id: String,
    val name: String,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_preset") val isPreset: Boolean = false,
)

@Serializable
data class CategoriesResponse(val items: List<Category> = emptyList())

@Serializable
data class Attachment(
    val id: String,
    @SerialName("event_id") val eventId: String = "",
    @SerialName("sort_order") val sortOrder: Int = 0,
    val sha256: String = "",
    val mime: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    @SerialName("thumb_url") val thumbUrl: String = "",
    @SerialName("original_url") val originalUrl: String = "",
    @SerialName("local_path") val localPath: String? = null,
)

@Serializable
data class AttachmentsResponse(val items: List<Attachment> = emptyList())

@Serializable
data class EventLog(
    val id: String,
    @SerialName("event_id") val eventId: String = "",
    val action: String = "",
    @SerialName("happened_at") val happenedAt: String? = null,
    @SerialName("from_due_date") val fromDueDate: String? = null,
    @SerialName("to_due_date") val toDueDate: String? = null,
    val note: String = "",
)

@Serializable
data class EventItem(
    val id: String,
    val title: String,
    @SerialName("category_id") val categoryId: String,
    @SerialName("category_name") val categoryName: String = "",
    val mode: String = "reminder",
    @SerialName("calendar_type") val calendarType: String = "solar",
    @SerialName("lunar_month") val lunarMonth: Int? = null,
    @SerialName("lunar_day") val lunarDay: Int? = null,
    @SerialName("lunar_is_leap") val lunarIsLeap: Boolean = false,
    @SerialName("lunar_label") val lunarLabel: String? = null,
    @SerialName("next_due_date") val nextDueDate: String = "",
    @SerialName("repeat_unit") val repeatUnit: String = "none",
    @SerialName("repeat_interval") val repeatInterval: Int = 1,
    @SerialName("repeat_mode") val repeatMode: String = "fixed_schedule",
    @SerialName("repeat_label") val repeatLabel: String = "",
    @SerialName("anchor_month") val anchorMonth: Int? = null,
    @SerialName("anchor_day") val anchorDay: Int? = null,
    @SerialName("lead_days") val leadDays: Int = 7,
    val note: String = "",
    val archived: Boolean = false,
    @SerialName("last_completed_at") val lastCompletedAt: String? = null,
    val status: String = "later",
    @SerialName("days_until") val daysUntil: Int? = null,
    val rev: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("attachment_count") val attachmentCount: Int = 0,
    @SerialName("cover_thumb_url") val coverThumbUrl: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val logs: List<EventLog> = emptyList(),
)

@Serializable
data class EventsResponse(val items: List<EventItem> = emptyList())

@Serializable
data class TimelineItem(
    val id: String,
    val title: String,
    @SerialName("sort_date") val sortDate: String = "",
    @SerialName("category_id") val categoryId: String = "",
    @SerialName("category_name") val categoryName: String = "",
    val mode: String = "reminder",
    @SerialName("calendar_type") val calendarType: String = "solar",
    @SerialName("lunar_label") val lunarLabel: String? = null,
    @SerialName("next_due_date") val nextDueDate: String = "",
    @SerialName("repeat_unit") val repeatUnit: String = "none",
    @SerialName("repeat_interval") val repeatInterval: Int = 1,
    @SerialName("repeat_mode") val repeatMode: String = "fixed_schedule",
    @SerialName("repeat_label") val repeatLabel: String = "",
    @SerialName("anchor_month") val anchorMonth: Int? = null,
    @SerialName("anchor_day") val anchorDay: Int? = null,
    @SerialName("lead_days") val leadDays: Int = 7,
    val note: String = "",
    val archived: Boolean = false,
    val status: String = "later",
    @SerialName("days_until") val daysUntil: Int? = null,
    @SerialName("last_completed_at") val lastCompletedAt: String? = null,
    @SerialName("attachment_count") val attachmentCount: Int = 0,
    @SerialName("cover_thumb_url") val coverThumbUrl: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class TimelineResponse(
    val items: List<TimelineItem> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    @SerialName("page_size") val pageSize: Int = 20,
)

@Serializable
data class CalendarHoliday(val name: String = "", @SerialName("is_off_day") val isOffDay: Boolean = false)

@Serializable
data class CalendarEvent(
    val id: String,
    val title: String,
    @SerialName("category_id") val categoryId: String = "",
    @SerialName("category_name") val categoryName: String = "",
    val status: String = "later",
    @SerialName("is_real") val isReal: Boolean = true,
    @SerialName("next_due_date") val nextDueDate: String = "",
    @SerialName("lunar_label") val lunarLabel: String? = null,
)

@Serializable
data class CalendarDay(
    val date: String,
    val holidays: List<CalendarHoliday> = emptyList(),
    val events: List<CalendarEvent> = emptyList(),
)

@Serializable
data class CalendarResponse(
    val year: Int,
    val month: Int,
    val days: List<CalendarDay> = emptyList(),
)

@Serializable
data class HolidayItem(
    val date: String,
    val name: String = "",
    @SerialName("is_off_day") val isOffDay: Boolean = false,
    val year: Int = 0,
)

@Serializable
data class HolidaysResponse(val year: Int = 0, val items: List<HolidayItem> = emptyList())

@Serializable
data class CalendarWeekendHighlight(
    @SerialName("start_date") val startDate: String = "",
    @SerialName("end_date") val endDate: String = "",
    @SerialName("days_until") val daysUntil: Int = 0,
    @SerialName("is_weekend") val isWeekend: Boolean = false,
    val weekday: String = "",
)

@Serializable
data class CalendarTermHighlight(
    val name: String = "",
    val date: String = "",
    @SerialName("days_until") val daysUntil: Int = 0,
    val weekday: String = "",
)

@Serializable
data class CalendarFestivalHighlight(
    val name: String = "",
    val date: String = "",
    @SerialName("end_date") val endDate: String? = null,
    @SerialName("is_holiday") val isHoliday: Boolean = false,
    @SerialName("days_until") val daysUntil: Int = 0,
    val weekday: String = "",
)

@Serializable
data class CalendarHighlights(
    val today: String = "",
    val weekend: CalendarWeekendHighlight = CalendarWeekendHighlight(),
    @SerialName("solar_terms") val solarTerms: List<CalendarTermHighlight> = emptyList(),
    val festivals: List<CalendarFestivalHighlight> = emptyList(),
)

@Serializable
data class NotifySettings(
    @SerialName("default_lead_days") val defaultLeadDays: Int = 7,
    @SerialName("holiday_remind_days") val holidayRemindDays: Int = 7,
)

@Serializable
data class CompleteRequest(
    @SerialName("done_on") val doneOn: String? = null,
    val note: String = "",
)

@Serializable
data class EventPayload(
    val title: String,
    @SerialName("category_id") val categoryId: String,
    val mode: String = "reminder",
    @SerialName("calendar_type") val calendarType: String = "solar",
    @SerialName("lunar_month") val lunarMonth: Int? = null,
    @SerialName("lunar_day") val lunarDay: Int? = null,
    @SerialName("lunar_is_leap") val lunarIsLeap: Boolean? = null,
    @SerialName("next_due_date") val nextDueDate: String? = null,
    @SerialName("repeat_unit") val repeatUnit: String = "none",
    @SerialName("repeat_interval") val repeatInterval: Int = 1,
    @SerialName("repeat_mode") val repeatMode: String = "fixed_schedule",
    @SerialName("lead_days") val leadDays: Int = 7,
    val note: String = "",
    val archived: Boolean? = null,
)
