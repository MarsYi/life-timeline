package com.chenghuang.util

import com.chenghuang.data.model.CalendarResponse
import com.chenghuang.data.model.EventItem
import com.chenghuang.data.model.EventLog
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

    fun addMonths(base: LocalDate, months: Int, anchorDay: Int? = null): LocalDate {
        val total = base.monthValue - 1 + months
        val year = base.year + Math.floorDiv(total, 12)
        val month = Math.floorMod(total, 12) + 1
        val day = anchorDay ?: base.dayOfMonth
        return LocalDate.of(year, month, day.coerceAtMost(YearMonth.of(year, month).lengthOfMonth()))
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
        val fromDue = parseDate(
            effectiveDueDate(
                nextDueDate = event.nextDueDate,
                archived = event.archived,
                calendarType = event.calendarType,
                repeatUnit = event.repeatUnit,
                repeatMode = event.repeatMode,
                repeatInterval = event.repeatInterval,
                anchorMonth = event.anchorMonth,
                anchorDay = event.anchorDay,
                today = doneOn,
            ),
        ) ?: return null
        val toDue = advanceAfterComplete(event, fromDue, doneOn) ?: return null
        return toDue.toString()
    }

    /** 按与后端一致的重复规则计算完成后下一次到期日；一次性事件返回 null（归档）。 */
    fun advanceAfterComplete(event: EventItem, fromDue: LocalDate, doneOn: LocalDate): LocalDate? {
        if (event.repeatUnit == "none") return null
        val interval = event.repeatInterval.coerceAtLeast(1)
        if (event.repeatMode == "after_completion") {
            return addMonthsOrDaysOrYears(doneOn, interval, event.repeatUnit, doneOn.monthValue, doneOn.dayOfMonth)
        }
        val target = maxOf(fromDue, doneOn).plusDays(1)
        return when (event.repeatUnit) {
            "day" -> {
                val step = interval
                val gap = ChronoUnit.DAYS.between(fromDue, target)
                val k = maxOf(1, (gap + step - 1) / step)
                fromDue.plusDays(step * k)
            }
            "month" -> {
                val anchorDay = event.anchorDay ?: fromDue.dayOfMonth
                var k = 1
                while (k < 6000) {
                    val cand = addMonths(fromDue, interval * k, anchorDay)
                    if (!cand.isBefore(target)) return cand
                    k += 1
                }
                null
            }
            "year" -> {
                if (event.calendarType == "lunar") {
                    val month = event.lunarMonth ?: return null
                    val day = event.lunarDay ?: return null
                    return LunarCalendar.nextLunarOccurrence(month, day, event.lunarIsLeap, target)
                }
                val am = event.anchorMonth ?: fromDue.monthValue
                val ad = event.anchorDay ?: fromDue.dayOfMonth
                var k = 1
                while (k < 500) {
                    val cand = addYears(fromDue, interval * k, am, ad)
                    if (!cand.isBefore(target)) return cand
                    k += 1
                }
                null
            }
            else -> null
        }
    }

    private fun addMonthsOrDaysOrYears(
        base: LocalDate,
        interval: Int,
        unit: String,
        anchorMonth: Int,
        anchorDay: Int,
    ): LocalDate? = when (unit) {
        "day" -> base.plusDays(interval.toLong())
        "month" -> addMonths(base, interval, anchorDay)
        "year" -> addYears(base, interval, anchorMonth, anchorDay)
        else -> null
    }

    fun normalizeSchedule(
        calendarType: String,
        lunarMonth: Int?,
        lunarDay: Int?,
        lunarIsLeap: Boolean,
        nextDueDate: String?,
        repeatUnit: String,
        repeatInterval: Int,
        repeatMode: String,
        today: LocalDate,
    ): NormalizedSchedule {
        if (calendarType == "lunar") {
            val m = lunarMonth ?: 1
            val d = lunarDay ?: 1
            val due = LunarCalendar.nextLunarOccurrence(m, d, lunarIsLeap, today)?.toString()
                ?: nextDueDate.orEmpty()
            return NormalizedSchedule(
                nextDueDate = due,
                repeatUnit = "year",
                repeatInterval = 1,
                repeatMode = "fixed_schedule",
                anchorMonth = null,
                anchorDay = null,
                lunarMonth = m,
                lunarDay = d,
                lunarIsLeap = lunarIsLeap,
            )
        }
        val dueStr = nextDueDate ?: today.toString()
        val due = parseDate(dueStr) ?: today
        val unit = if (repeatUnit == "none") "none" else repeatUnit
        return NormalizedSchedule(
            nextDueDate = due.toString(),
            repeatUnit = unit,
            repeatInterval = if (unit == "none") 1 else repeatInterval.coerceIn(1, 999),
            repeatMode = if (unit == "none") "fixed_schedule" else repeatMode,
            anchorMonth = due.monthValue,
            anchorDay = due.dayOfMonth,
            lunarMonth = null,
            lunarDay = null,
            lunarIsLeap = false,
        )
    }

    data class NormalizedSchedule(
        val nextDueDate: String,
        val repeatUnit: String,
        val repeatInterval: Int,
        val repeatMode: String,
        val anchorMonth: Int?,
        val anchorDay: Int?,
        val lunarMonth: Int?,
        val lunarDay: Int?,
        val lunarIsLeap: Boolean,
    )

    data class CompleteOutcome(
        val updated: EventItem,
        val fromDue: String,
        val toDue: String?,
    )

    fun complete(
        event: EventItem,
        doneOn: LocalDate,
        note: String,
        nowIso: String,
        logId: String,
    ): CompleteOutcome {
        val fromDueStr = effectiveDueDate(
            nextDueDate = event.nextDueDate,
            archived = event.archived,
            calendarType = event.calendarType,
            repeatUnit = event.repeatUnit,
            repeatMode = event.repeatMode,
            repeatInterval = event.repeatInterval,
            anchorMonth = event.anchorMonth,
            anchorDay = event.anchorDay,
            today = doneOn,
        )
        val fromDue = parseDate(fromDueStr) ?: doneOn
        val toDue = advanceAfterComplete(event, fromDue, doneOn)
        val archived = toDue == null
        val newDue = (toDue ?: fromDue).toString()
        var anchorMonth = event.anchorMonth
        var anchorDay = event.anchorDay
        if (toDue != null && event.repeatMode == "after_completion" && event.calendarType != "lunar") {
            anchorMonth = toDue.monthValue
            anchorDay = toDue.dayOfMonth
        }
        val log = EventLog(
            id = logId,
            eventId = event.id,
            action = "complete",
            happenedAt = nowIso,
            fromDueDate = fromDue.toString(),
            toDueDate = toDue?.toString(),
            note = note,
        )
        val updated = event.copy(
            nextDueDate = newDue,
            archived = archived,
            anchorMonth = anchorMonth,
            anchorDay = anchorDay,
            lastCompletedAt = nowIso,
            updatedAt = nowIso,
            logs = listOf(log) + event.logs,
        )
        return CompleteOutcome(updated, fromDue.toString(), toDue?.toString())
    }

    /** 与后端 occurrences_between 对齐的月历投影（含周期事件的预计日期）。 */
    fun occurrencesBetween(event: EventItem, start: LocalDate, end: LocalDate, today: LocalDate): List<Pair<LocalDate, Boolean>> {
        if (start.isAfter(end)) return emptyList()
        val baseDue = parseDate(event.nextDueDate) ?: return emptyList()
        if (event.archived || event.repeatUnit == "none") {
            return if (!baseDue.isBefore(start) && !baseDue.isAfter(end)) listOf(baseDue to true) else emptyList()
        }
        val interval = event.repeatInterval.coerceAtLeast(1)
        var nxt = baseDue
        if (event.calendarType != "lunar" && event.repeatUnit == "year" && event.repeatMode == "fixed_schedule") {
            nxt = nextAnnualOccurrence(nxt, today, interval, event.anchorMonth, event.anchorDay)
        }
        if (event.repeatMode != "fixed_schedule") {
            return if (!nxt.isBefore(start) && !nxt.isAfter(end)) listOf(nxt to true) else emptyList()
        }
        return when {
            event.calendarType == "lunar" && event.repeatUnit == "year" -> {
                val month = event.lunarMonth ?: return emptyList()
                val day = event.lunarDay ?: return emptyList()
                LunarCalendar.lunarOccurrencesBetween(month, day, event.lunarIsLeap, start, end)
                    .map { it to (it == nxt) }
            }
            event.repeatUnit == "year" -> {
                val am = event.anchorMonth ?: nxt.monthValue
                val ad = event.anchorDay ?: nxt.dayOfMonth
                val out = mutableListOf<Pair<LocalDate, Boolean>>()
                for (y in (start.year - 1)..(end.year + 1)) {
                    val cand = addYears(LocalDate.of(y, 1, 1), 0, am, ad)
                    if (!cand.isBefore(start) && !cand.isAfter(end)) out += cand to (cand == nxt)
                }
                out.sortBy { it.first }
                out
            }
            event.repeatUnit == "month" -> {
                val anchorDay = event.anchorDay ?: nxt.dayOfMonth
                val out = mutableListOf<Pair<LocalDate, Boolean>>()
                var k = 0
                while (k < 6000) {
                    val cand = addMonths(nxt, interval * k, anchorDay)
                    if (cand.isAfter(end)) break
                    if (!cand.isBefore(start)) out += cand to (k == 0)
                    k += 1
                }
                out
            }
            event.repeatUnit == "day" -> {
                val out = mutableListOf<Pair<LocalDate, Boolean>>()
                var k = 0L
                if (nxt.isBefore(start)) {
                    k = (ChronoUnit.DAYS.between(nxt, start) / interval).coerceAtLeast(0)
                }
                while (k < 100000) {
                    val cand = nxt.plusDays(interval * k)
                    if (cand.isAfter(end)) break
                    if (!cand.isBefore(start)) out += cand to (k == 0L)
                    k += 1
                }
                out
            }
            else -> emptyList()
        }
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
    if (mode == "record") {
        return copy(sortDate = nextDueDate, status = "recorded", daysUntil = null, repeatLabel = "仅记录")
    }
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
    if (mode == "record") {
        return copy(status = "recorded", daysUntil = null, repeatLabel = "仅记录")
    }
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
