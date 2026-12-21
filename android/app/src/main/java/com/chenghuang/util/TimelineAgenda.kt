package com.chenghuang.util

import com.chenghuang.data.model.CalendarHighlights
import com.chenghuang.data.model.TimelineItem
import java.time.LocalDate

enum class HolidayAgendaKind { WEEKEND, SOLAR_TERM, FESTIVAL }

data class HolidayAgendaEntry(
    val kind: HolidayAgendaKind,
    val title: String,
    val date: String,
    val endDate: String? = null,
    val daysUntil: Int = 0,
    val weekday: String = "",
    val isOffDay: Boolean = false,
    val inProgress: Boolean = false,
) {
    val key: String get() = "holiday_${kind.name.lowercase()}_${date}_$title"
}

sealed interface TimelineAgendaEntry {
    val key: String
    val date: String

    data class Event(val item: TimelineItem) : TimelineAgendaEntry {
        override val key: String get() = "event_${item.id}"
        override val date: String get() = item.sortDate.ifBlank { item.nextDueDate }
    }

    data class Holiday(val entry: HolidayAgendaEntry) : TimelineAgendaEntry {
        override val key: String get() = entry.key
        override val date: String get() = entry.date
    }
}

fun buildTimelineAgenda(
    events: List<TimelineItem>,
    highlights: CalendarHighlights?,
    mergeHolidays: Boolean,
): List<TimelineAgendaEntry> {
    val active = events.filter { !it.archived && it.status != "completed" }
    val archived = events.filter { it.archived || it.status == "completed" }

    val entries = mutableListOf<TimelineAgendaEntry>()
    active.forEach { entries += TimelineAgendaEntry.Event(it) }
    if (mergeHolidays && highlights != null) {
        val weekend = highlights.weekend
        val weekendDate = when {
            weekend.startDate.isBlank() -> ""
            weekend.isWeekend -> highlights.today.ifBlank { weekend.startDate }
            else -> weekend.startDate
        }
        if (weekendDate.isNotBlank()) {
            entries += TimelineAgendaEntry.Holiday(
                HolidayAgendaEntry(
                    kind = HolidayAgendaKind.WEEKEND,
                    title = "周末",
                    date = weekendDate,
                    endDate = weekend.endDate,
                    daysUntil = weekend.daysUntil,
                    weekday = weekend.weekday,
                    inProgress = weekend.isWeekend,
                ),
            )
        }
        highlights.festivals.forEach { festival ->
            entries += TimelineAgendaEntry.Holiday(
                HolidayAgendaEntry(
                    kind = HolidayAgendaKind.FESTIVAL,
                    title = festival.name,
                    date = festival.date,
                    endDate = festival.endDate,
                    daysUntil = festival.daysUntil,
                    weekday = festival.weekday,
                    isOffDay = festival.isHoliday,
                ),
            )
        }
        highlights.solarTerms.take(2).forEach { term ->
            entries += TimelineAgendaEntry.Holiday(
                HolidayAgendaEntry(
                    kind = HolidayAgendaKind.SOLAR_TERM,
                    title = term.name,
                    date = term.date,
                    daysUntil = term.daysUntil,
                    weekday = term.weekday,
                ),
            )
        }
    }

    val sorted = entries.sortedWith(
        compareBy<TimelineAgendaEntry>(
            { parseDate(it.date) ?: LocalDate.MAX },
            { entryRank(it) },
            { it.date },
            { it.key },
        ),
    )
    return sorted + archived.map { TimelineAgendaEntry.Event(it) }
}

private fun entryRank(entry: TimelineAgendaEntry): Int = when (entry) {
    is TimelineAgendaEntry.Event -> 0
    is TimelineAgendaEntry.Holiday -> when (entry.entry.kind) {
        HolidayAgendaKind.WEEKEND -> 1
        HolidayAgendaKind.FESTIVAL -> 2
        HolidayAgendaKind.SOLAR_TERM -> 3
    }
}
