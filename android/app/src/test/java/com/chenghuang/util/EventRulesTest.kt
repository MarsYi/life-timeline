package com.chenghuang.util

import com.chenghuang.data.model.CalendarDay
import com.chenghuang.data.model.CalendarEvent
import com.chenghuang.data.model.CalendarResponse
import com.chenghuang.data.model.EventItem
import com.chenghuang.data.model.TimelineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class EventRulesTest {
    private val today = LocalDate.of(2026, 12, 19)

    private fun anniversary(
        nextDueDate: String = "2026-05-21",
        calendarType: String = "solar",
        archived: Boolean = false,
        repeatUnit: String = "year",
        repeatInterval: Int = 1,
        repeatMode: String = "fixed_schedule",
        leadDays: Int = 7,
    ) = EventItem(
        id = "e1",
        title = "结婚纪念日",
        categoryId = "c1",
        calendarType = calendarType,
        nextDueDate = nextDueDate,
        repeatUnit = repeatUnit,
        repeatInterval = repeatInterval,
        repeatMode = repeatMode,
        leadDays = leadDays,
        archived = archived,
        status = "overdue",
        daysUntil = -214,
    )

    @Test
    fun yearlyFixedAnniversaryRollsToNextOccurrence() {
        val projected = anniversary().withEffectiveSchedule(today)
        assertEquals("2027-05-21", projected.nextDueDate)
        assertEquals("later", projected.status)
        assertTrue((projected.daysUntil ?: 0) > 0)
        assertEquals("每年（固定日期）", projected.repeatLabel)
    }

    @Test
    fun anniversaryUsesTodayStatusOnTheDay() {
        val projected = anniversary().withEffectiveSchedule(LocalDate.of(2027, 5, 21))
        assertEquals("2027-05-21", projected.nextDueDate)
        assertEquals("today", projected.status)
        assertEquals(0, projected.daysUntil)
    }

    @Test
    fun anniversaryRespectsIntervalYears() {
        val projected = anniversary(nextDueDate = "2024-05-21", repeatInterval = 2).withEffectiveSchedule(today)
        assertEquals("2028-05-21", projected.nextDueDate)
        assertEquals("later", projected.status)
    }

    @Test
    fun archivedAnniversaryDoesNotRoll() {
        val projected = anniversary(archived = true).withEffectiveSchedule(today)
        assertEquals("2026-05-21", projected.nextDueDate)
        assertEquals("completed", projected.status)
        assertNull(projected.daysUntil)
    }

    @Test
    fun afterCompletionAndLunarSchedulesStayOverdue() {
        val after = anniversary(repeatMode = "after_completion").withEffectiveSchedule(today)
        assertEquals("2026-05-21", after.nextDueDate)
        assertEquals("overdue", after.status)

        val lunar = anniversary(calendarType = "lunar").withEffectiveSchedule(today)
        assertEquals("2026-05-21", lunar.nextDueDate)
        assertEquals("overdue", lunar.status)
    }

    @Test
    fun leapDayAnchorClampsToMonthEnd() {
        assertEquals(
            LocalDate.of(2025, 2, 28),
            EventRules.nextAnnualOccurrence(LocalDate.of(2024, 2, 29), LocalDate.of(2025, 1, 1), 1, 2, 29),
        )
        assertEquals(
            LocalDate.of(2026, 2, 28),
            EventRules.nextAnnualOccurrence(LocalDate.of(2024, 2, 29), LocalDate.of(2025, 3, 1), 1, 2, 29),
        )
    }

    @Test
    fun calendarProjectsRealAndProjectedOccurrences() {
        val meta = mapOf("e1" to anniversary())
        val staleReal = CalendarEvent(
            id = "e1",
            title = "结婚纪念日",
            status = "overdue",
            isReal = true,
            nextDueDate = "2026-05-21",
        )
        val staleProjection = staleReal.copy(status = "projected", isReal = false)
        val response = CalendarResponse(
            year = 2026,
            month = 5,
            days = listOf(
                CalendarDay(date = "2026-05-21", events = listOf(staleReal)),
                CalendarDay(date = "2027-05-21", events = listOf(staleProjection)),
            ),
        )

        val projected = response.withEffectiveSchedule(meta, today)

        val past = projected.days[0].events.single()
        assertEquals("projected", past.status)
        assertFalse(past.isReal)
        assertEquals("2027-05-21", past.nextDueDate)

        val next = projected.days[1].events.single()
        assertEquals("later", next.status)
        assertTrue(next.isReal)
        assertEquals("2027-05-21", next.nextDueDate)
    }

    @Test
    fun completingAnniversaryAdvancesFromEffectiveDue() {
        val ev = anniversary(nextDueDate = "2027-05-21")
        assertEquals(
            "2028-05-21",
            EventRules.nextFixedDueAfterComplete(ev, LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 21)),
        )
        assertEquals(
            "2028-05-21",
            EventRules.nextFixedDueAfterComplete(ev, LocalDate.of(2027, 5, 21), LocalDate.of(2027, 5, 21)),
        )
        assertNull(
            EventRules.nextFixedDueAfterComplete(
                anniversary(repeatMode = "after_completion"),
                LocalDate.of(2026, 12, 21),
                LocalDate.of(2026, 12, 21),
            ),
        )
    }

    @Test
    fun timelineSortsByEffectiveDueDate() {
        val items = listOf(
            TimelineItem(
                id = "anniv",
                title = "恋爱日",
                sortDate = "2026-05-21",
                nextDueDate = "2026-05-21",
                repeatUnit = "year",
                repeatMode = "fixed_schedule",
                status = "overdue",
            ),
            TimelineItem(
                id = "birthday",
                title = "对象生日",
                sortDate = "2027-01-13",
                nextDueDate = "2027-01-13",
                calendarType = "lunar",
                repeatUnit = "year",
                repeatMode = "fixed_schedule",
                status = "later",
            ),
        )

        val sorted = items.map { it.withEffectiveSchedule(today) }.sortedWith(TIMELINE_ORDER)

        assertEquals(listOf("birthday", "anniv"), sorted.map { it.id })
        assertEquals("2027-05-21", sorted[1].nextDueDate)
        assertEquals("later", sorted[1].status)
    }
}
