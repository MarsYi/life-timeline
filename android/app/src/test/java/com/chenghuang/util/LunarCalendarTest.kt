package com.chenghuang.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class LunarCalendarTest {
    @Test
    fun convertsKnownFestivalDates() {
        assertEquals(LocalDate.of(2025, 10, 6), LunarCalendar.lunarToSolar(2025, 8, 15))
        assertEquals(LocalDate.of(2026, 2, 17), LunarCalendar.lunarToSolar(2026, 1, 1))
        assertEquals(
            LunarCalendar.LunarDate(2025, 8, 15, false),
            LunarCalendar.solarToLunar(LocalDate.of(2025, 10, 6)),
        )
    }

    @Test
    fun convertsLeapMonthAndFallsBackWhenLeapMonthMissing() {
        assertEquals(LocalDate.of(2025, 7, 25), LunarCalendar.lunarToSolar(2025, 6, 1, isLeap = true))
        assertEquals(LocalDate.of(2024, 7, 6), LunarCalendar.lunarToSolar(2024, 6, 1, isLeap = true))
        assertEquals(
            LunarCalendar.LunarDate(2025, 6, 1, true),
            LunarCalendar.solarToLunar(LocalDate.of(2025, 7, 25)),
        )
    }

    @Test
    fun dayThirtyFallsBackToDayTwentyNine() {
        assertEquals(LocalDate.of(2025, 8, 22), LunarCalendar.lunarToSolar(2025, 6, 30, isLeap = true))
    }

    @Test
    fun findsNextOccurrenceAcrossYears() {
        assertEquals(
            LocalDate.of(2026, 9, 25),
            LunarCalendar.nextLunarOccurrence(8, 15, false, LocalDate.of(2025, 10, 7)),
        )
        assertEquals(
            LocalDate.of(2026, 2, 17),
            LunarCalendar.nextLunarOccurrence(1, 1, false, LocalDate.of(2026, 2, 17)),
        )
    }

    @Test
    fun occurrencesBetweenListsOnlyInRange() {
        val dates = LunarCalendar.lunarOccurrencesBetween(
            8,
            15,
            false,
            LocalDate.of(2025, 1, 1),
            LocalDate.of(2026, 12, 31),
        )
        assertEquals(listOf(LocalDate.of(2025, 10, 6), LocalDate.of(2026, 9, 25)), dates)
    }

    @Test
    fun rejectsOutOfRangeInput() {
        assertNull(LunarCalendar.lunarToSolar(1899, 1, 1))
        assertNull(LunarCalendar.lunarToSolar(2025, 13, 1))
        assertNull(LunarCalendar.lunarToSolar(2025, 1, 31))
    }
}
