package com.chenghuang.util

import com.chenghuang.data.model.HolidayItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarHighlightsCalcTest {
    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun weekendCountdownFromMonday() {
        val info = CalendarHighlightsCalc.weekendInfo(today)
        assertEquals(5, info.daysUntil)
        assertEquals("2026-12-26", info.startDate)
        assertEquals("2026-12-27", info.endDate)
        assertFalse(info.isWeekend)
        assertEquals("周六", info.weekday)
    }

    @Test
    fun weekendStateOnSaturdayAndSunday() {
        val sat = CalendarHighlightsCalc.weekendInfo(LocalDate.of(2026, 12, 26))
        assertTrue(sat.isWeekend)
        assertEquals(0, sat.daysUntil)
        assertEquals("2026-12-26", sat.startDate)
        assertTrue(CalendarHighlightsCalc.weekendInfo(LocalDate.of(2026, 12, 27)).weekday == "周日")
    }

    @Test
    fun nextSolarTermsFromWinterSolsticeEve() {
        val terms = CalendarHighlightsCalc.upcomingSolarTerms(today)
        assertEquals(3, terms.size)
        assertEquals("冬至", terms[0].name)
        assertEquals("2026-12-22", terms[0].date)
        assertEquals(1, terms[0].daysUntil)
        assertEquals("小寒", terms[1].name)
        assertEquals("2027-01-05", terms[1].date)
        assertEquals("大寒", terms[2].name)
        assertEquals("2027-01-20", terms[2].date)
    }

    @Test
    fun festivalsAreFutureAndSorted() {
        val festivals = CalendarHighlightsCalc.upcomingFestivals(today)
        val dates = festivals.map { it.date }
        assertEquals(dates.sorted(), dates)
        assertTrue(festivals.all { it.daysUntil >= 0 })
        val byName = festivals.associate { it.name to it.date }
        assertEquals("2027-01-01", byName["元旦"])
        assertEquals("2027-01-15", byName["腊八节"])
        assertEquals("2027-02-05", byName["除夕"])
        assertEquals("2027-02-06", byName["春节"])
    }

    @Test
    fun holidaysMergeIntoFestivalSegment() {
        val holidays = listOf(
            HolidayItem(date = "2027-01-01", name = "元旦", isOffDay = true, year = 2027),
            HolidayItem(date = "2027-01-02", name = "元旦", isOffDay = true, year = 2027),
            HolidayItem(date = "2027-01-03", name = "元旦", isOffDay = true, year = 2027),
            HolidayItem(date = "2027-01-04", name = "元旦调休", isOffDay = false, year = 2027),
        )
        val festivals = CalendarHighlightsCalc.upcomingFestivals(today, holidays)
        val newYear = festivals.first { it.name == "元旦" }
        assertTrue(newYear.isHoliday)
        assertEquals("2027-01-01", newYear.date)
        assertEquals("2027-01-03", newYear.endDate)
        assertEquals(11, newYear.daysUntil)
    }

    @Test
    fun buildReturnsAllHighlightSections() {
        val highlights = CalendarHighlightsCalc.build(today)
        assertEquals("2026-12-21", highlights.today)
        assertEquals(5, highlights.weekend.daysUntil)
        assertEquals(3, highlights.solarTerms.size)
        assertEquals(6, highlights.festivals.size)
    }
}
