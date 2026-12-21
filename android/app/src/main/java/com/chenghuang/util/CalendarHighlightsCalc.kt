package com.chenghuang.util

import com.chenghuang.data.model.CalendarFestivalHighlight
import com.chenghuang.data.model.CalendarHighlights
import com.chenghuang.data.model.CalendarTermHighlight
import com.chenghuang.data.model.CalendarWeekendHighlight
import com.chenghuang.data.model.HolidayItem
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object CalendarHighlightsCalc {
    private val WEEKDAY_CN = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    private val SOLAR_FESTIVALS = listOf(
        Triple("元旦", 1, 1),
        Triple("情人节", 2, 14),
        Triple("妇女节", 3, 8),
        Triple("植树节", 3, 12),
        Triple("劳动节", 5, 1),
        Triple("青年节", 5, 4),
        Triple("儿童节", 6, 1),
        Triple("建党节", 7, 1),
        Triple("建军节", 8, 1),
        Triple("教师节", 9, 10),
        Triple("国庆节", 10, 1),
        Triple("万圣节", 11, 1),
        Triple("平安夜", 12, 24),
        Triple("圣诞节", 12, 25),
    )

    private data class NamedDate(val date: LocalDate, val name: String)

    private data class HolidaySegment(
        val start: LocalDate,
        var end: LocalDate,
        val names: MutableList<String>,
    )

    fun build(today: LocalDate, holidays: List<HolidayItem> = emptyList()): CalendarHighlights =
        CalendarHighlights(
            today = today.toString(),
            weekend = weekendInfo(today),
            solarTerms = upcomingSolarTerms(today),
            festivals = upcomingFestivals(today, holidays),
        )

    fun weekendInfo(today: LocalDate): CalendarWeekendHighlight {
        val wd = today.dayOfWeek.value
        if (wd < 6) {
            val sat = today.plusDays((6 - wd).toLong())
            val sun = sat.plusDays(1)
            return CalendarWeekendHighlight(
                startDate = sat.toString(),
                endDate = sun.toString(),
                daysUntil = ChronoUnit.DAYS.between(today, sat).toInt(),
                isWeekend = false,
                weekday = "周六",
            )
        }
        val sat = today.minusDays((wd - 6).toLong())
        val sun = sat.plusDays(1)
        return CalendarWeekendHighlight(
            startDate = sat.toString(),
            endDate = sun.toString(),
            daysUntil = 0,
            isWeekend = true,
            weekday = WEEKDAY_CN[wd - 1],
        )
    }

    fun upcomingSolarTerms(today: LocalDate, limit: Int = 3): List<CalendarTermHighlight> {
        val out = mutableListOf<CalendarTermHighlight>()
        for (year in listOf(today.year, today.year + 1)) {
            for (term in solarTermsForYear(year)) {
                if (term.date.isBefore(today)) continue
                out += CalendarTermHighlight(
                    name = term.name,
                    date = term.date.toString(),
                    daysUntil = ChronoUnit.DAYS.between(today, term.date).toInt(),
                    weekday = weekdayCn(term.date),
                )
                if (out.size >= limit) return out
            }
        }
        return out
    }

    private fun solarTermsForYear(year: Int): List<NamedDate> {
        val index = year - CalendarHighlightData.SOLAR_TERM_FIRST_YEAR
        val days = CalendarHighlightData.SOLAR_TERM_DAYS.getOrNull(index) ?: return emptyList()
        return CalendarHighlightData.SOLAR_TERM_NAMES.mapIndexed { i, name ->
            NamedDate(LocalDate.of(year, i / 2 + 1, days[i]), name)
        }
    }

    fun upcomingFestivals(
        today: LocalDate,
        holidays: List<HolidayItem> = emptyList(),
        limit: Int = 6,
    ): List<CalendarFestivalHighlight> {
        val computed = computedFestivals(today)
        val segments = holidaySegments(holidays, today)
        val used = mutableSetOf<Int>()
        val merged = mutableListOf<CalendarFestivalHighlight>()

        for (item in computed) {
            val matchIndex = segments.indices.firstOrNull { idx ->
                if (idx in used) return@firstOrNull false
                val seg = segments[idx]
                val segNames = seg.names.map(::normName).toSet()
                normName(item.name) in segNames ||
                    (!item.date.isBefore(seg.start) && !item.date.isAfter(seg.end))
            }
            if (matchIndex != null) {
                val seg = segments[matchIndex]
                used += matchIndex
                merged += CalendarFestivalHighlight(
                    name = item.name,
                    date = minOf(item.date, seg.start).toString(),
                    endDate = seg.end.toString(),
                    isHoliday = true,
                )
            } else {
                merged += CalendarFestivalHighlight(
                    name = item.name,
                    date = item.date.toString(),
                )
            }
        }

        segments.forEachIndexed { idx, seg ->
            if (idx !in used) {
                merged += CalendarFestivalHighlight(
                    name = seg.names.joinToString("、"),
                    date = seg.start.toString(),
                    endDate = seg.end.toString(),
                    isHoliday = true,
                )
            }
        }

        merged.sortWith(compareBy { it.date })
        val deduped = mutableListOf<CalendarFestivalHighlight>()
        val seen = mutableSetOf<Pair<String, String>>()
        for (item in merged) {
            val key = item.date to normName(item.name)
            if (!seen.add(key)) continue
            val date = parseDate(item.date) ?: continue
            if (date.isBefore(today)) continue
            deduped += item.copy(
                daysUntil = ChronoUnit.DAYS.between(today, date).toInt(),
                weekday = weekdayCn(date),
            )
            if (deduped.size >= limit) break
        }
        return deduped
    }

    private fun computedFestivals(today: LocalDate): List<NamedDate> {
        val events = mutableListOf<NamedDate>()
        for (year in listOf(today.year, today.year + 1)) {
            for ((name, month, day) in SOLAR_FESTIVALS) {
                val date = LocalDate.of(year, month, day)
                if (!date.isBefore(today)) events += NamedDate(date, name)
            }
            val namedWeekdays = listOf(
                Triple("母亲节", 5, 2 to DayOfWeek.SUNDAY),
                Triple("父亲节", 6, 3 to DayOfWeek.SUNDAY),
                Triple("感恩节", 11, 4 to DayOfWeek.THURSDAY),
            )
            for ((name, month, rule) in namedWeekdays) {
                val date = nthWeekday(year, month, rule.second, rule.first)
                if (!date.isBefore(today)) events += NamedDate(date, name)
            }
        }

        val lunarYear = currentLunarYear(today)
        for (ly in (lunarYear - 1)..(lunarYear + 2)) {
            val dates = CalendarHighlightData.LUNAR_FESTIVAL_DATES
                .getOrNull(ly - CalendarHighlightData.LUNAR_FESTIVAL_FIRST_YEAR)
                ?: continue
            CalendarHighlightData.LUNAR_FESTIVAL_NAMES.forEachIndexed { idx, name ->
                val date = parseDate(dates.getOrNull(idx)) ?: return@forEachIndexed
                if (!date.isBefore(today)) events += NamedDate(date, name)
            }
        }

        val result = mutableListOf<NamedDate>()
        val seen = mutableSetOf<String>()
        for (event in events.sortedWith(compareBy({ it.date }, { it.name }))) {
            if (event.date.isBefore(today) || event.name in seen) continue
            seen += event.name
            result += event
        }
        return result
    }

    private fun currentLunarYear(today: LocalDate): Int {
        val springIndex = CalendarHighlightData.LUNAR_FESTIVAL_NAMES.indexOf("春节")
        var lunarYear = today.year - 1
        CalendarHighlightData.LUNAR_FESTIVAL_DATES.forEachIndexed { idx, dates ->
            val spring = parseDate(dates.getOrNull(springIndex)) ?: return@forEachIndexed
            if (!spring.isAfter(today)) {
                lunarYear = CalendarHighlightData.LUNAR_FESTIVAL_FIRST_YEAR + idx
            }
        }
        return lunarYear
    }

    private fun nthWeekday(year: Int, month: Int, dayOfWeek: DayOfWeek, n: Int): LocalDate {
        val first = LocalDate.of(year, month, 1)
        val offset = (dayOfWeek.value - first.dayOfWeek.value + 7) % 7
        return first.plusDays((offset + (n - 1) * 7).toLong())
    }

    private fun holidaySegments(
        holidays: List<HolidayItem>,
        today: LocalDate,
        days: Long = 240,
    ): List<HolidaySegment> {
        val end = today.plusDays(days)
        val offDays = holidays.mapNotNull { item ->
            if (!item.isOffDay) return@mapNotNull null
            val date = parseDate(item.date) ?: return@mapNotNull null
            if (date.isBefore(today) || date.isAfter(end)) return@mapNotNull null
            date to item.name
        }.sortedBy { it.first }

        val segments = mutableListOf<HolidaySegment>()
        for ((date, name) in offDays) {
            val last = segments.lastOrNull()
            if (last != null && ChronoUnit.DAYS.between(last.end, date) == 1L) {
                last.end = date
                if (name !in last.names) last.names += name
            } else {
                segments += HolidaySegment(date, date, mutableListOf(name))
            }
        }
        return segments
    }

    private fun normName(name: String): String =
        name.replace("节", "").replace("日", "").trim()

    private fun weekdayCn(date: LocalDate): String = WEEKDAY_CN[date.dayOfWeek.value - 1]
}
