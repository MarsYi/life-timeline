package com.chenghuang.util

import com.chenghuang.data.model.CalendarResponse
import com.chenghuang.data.model.EventItem
import com.chenghuang.data.model.TimelineItem
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

object EventRules {
    fun addYears(base: LocalDate, years: Int, anchorMonth: Int? = null, anchorDay: Int? = null): LocalDate {
        val month = anchorMonth ?: base.monthValue
        val day = anchorDay ?: base.dayOfMonth
        val year = base.year + years
        val maxDay = YearMonth.of(year, month).lengthOfMonth()
        return LocalDate.of(year, month, day.coerceAtMost(maxDay))
    }

    fun nextAnnualOccurrence(
        due: LocalDate,
        today: LocalDate,
        interval: Int = 1,
        anchorMonth: Int? = null,
        anchorDay: Int? = null,
    ): LocalDate {
        if (!due.isBefore(today)) return due
        val am = anchorMonth ?: due.monthValue
        val ad = anchorDay ?: due.dayOfMonth
        val step = interval.coerceAtLeast(1)
        var k = 1
        while (k < 500) {
            val cand = addYears(due, step * k, am, ad)
            if (!cand.isBefore(today)) return cand
            k += 1
        }
        return due
    }

    fun effectiveDueDate(
        nextDueDate: String,
        archived: Boolean,
        calendarType: String,
        repeatUnit: String,
        repeatMode: String,
        repeatInterval: Int,
        anchorMonth: Int? = null,
        anchorDay: Int? = null,
        today: LocalDate = LocalDate.now(),
    ): String {
        val due = parseDate(nextDueDate) ?: return nextDueDate
        if (archived || calendarType == "lunar") return due.toString()
        if (repeatUnit != "year" || repeatMode != "fixed_schedule") return due.toString()
        return nextAnnualOccurrence(due, today, repeatInterval, anchorMonth, anchorDay).toString()
    }

    fun nextFixedDueAfterComplete(event: EventItem, doneOn: LocalDate, today: LocalDate = LocalDate.now()): String? {
        if (event.archived || event.calendarType == "lunar") return null
        if (event.repeatUnit != "year" || event.repeatMode != "fixed_schedule") return null
        val due = parseDate(event.nextDueDate) ?: return null
        val effective = nextAnnualOccurrence(due, today, event.repeatInterval, event.anchorMonth, event.anchorDay)
        val target = maxOf(effective, doneOn).plusDays(1)
        val step = event.repeatInterval.coerceAtLeast(1)
        val am = event.anchorMonth ?: effective.monthValue
        val ad = event.anchorDay ?: effective.dayOfMonth
        var k = 1
        while (k < 500) {
            val cand = addYears(effective, step * k, am, ad)
            if (!cand.isBefore(target)) return cand.toString()
            k += 1
        }
        return null
    }

    data class Projection(val status: String, val daysUntil: Int?)

    fun project(dueDate: String, archived: Boolean, leadDays: Int, today: LocalDate): Projection? {
        if (archived) return Projection("completed", null)
        val due = parseDate(dueDate) ?: return null
        val days = ChronoUnit.DAYS.between(today, due).toInt()
        val status = when {
            days < 0 -> "overdue"
            days == 0 -> "today"
            days <= leadDays.coerceAtLeast(0) -> "upcoming"
            else -> "later"
        }
        return Projection(status, days)
    }
}

fun TimelineItem.withEffectiveSchedule(today: LocalDate = LocalDate.now()): TimelineItem {
    val due = EventRules.effectiveDueDate(
        nextDueDate = nextDueDate,
        archived = archived,
        calendarType = calendarType,
        repeatUnit = repeatUnit,
        repeatMode = repeatMode,
        repeatInterval = repeatInterval,
        anchorMonth = anchorMonth,
        anchorDay = anchorDay,
        today = today,
    )
    val projection = EventRules.project(due, archived, leadDays, today) ?: return this
    return copy(
        nextDueDate = due,
        sortDate = due,
        status = projection.status,
        daysUntil = projection.daysUntil,
        repeatLabel = repeatLabel.ifBlank { repeatLabelOf(calendarType, repeatUnit, repeatInterval, repeatMode) },
    )
}

fun EventItem.withEffectiveSchedule(today: LocalDate = LocalDate.now()): EventItem {
    val due = EventRules.effectiveDueDate(
        nextDueDate = nextDueDate,
        archived = archived,
        calendarType = calendarType,
        repeatUnit = repeatUnit,
        repeatMode = repeatMode,
        repeatInterval = repeatInterval,
        anchorMonth = anchorMonth,
        anchorDay = anchorDay,
        today = today,
    )
    val projection = EventRules.project(due, archived, leadDays, today) ?: return this
    return copy(
        nextDueDate = due,
        status = projection.status,
        daysUntil = projection.daysUntil,
        repeatLabel = repeatLabel.ifBlank { repeatLabelOf(calendarType, repeatUnit, repeatInterval, repeatMode) },
    )
}

fun CalendarResponse.withEffectiveSchedule(
    eventsById: Map<String, EventItem>,
    today: LocalDate = LocalDate.now(),
): CalendarResponse {
    if (eventsById.isEmpty()) return this
    val projectedDays = days.map { day ->
        val events = day.events.map { calEvent ->
            val full = eventsById[calEvent.id] ?: return@map calEvent
            val due = EventRules.effectiveDueDate(
                nextDueDate = full.nextDueDate,
                archived = full.archived,
                calendarType = full.calendarType,
                repeatUnit = full.repeatUnit,
                repeatMode = full.repeatMode,
                repeatInterval = full.repeatInterval,
                anchorMonth = full.anchorMonth,
                anchorDay = full.anchorDay,
                today = today,
            )
            val projection = EventRules.project(due, full.archived, full.leadDays, today) ?: return@map calEvent
            val isReal = day.date == due
            calEvent.copy(
                status = if (isReal) projection.status else "projected",
                isReal = isReal,
                nextDueDate = due,
            )
        }
        day.copy(events = events)
    }
    return copy(days = projectedDays)
}

val TIMELINE_ORDER: Comparator<TimelineItem> = compareBy<TimelineItem>(
    { it.archived },
    { it.nextDueDate },
    { it.createdAt ?: "" },
)
