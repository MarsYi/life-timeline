package com.chenghuang.util

import com.chenghuang.data.model.EventItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderPlannerTest {
    private fun event(
        id: String = "e1",
        title: String = "身份证到期",
        due: String,
        leadDays: Int = 7,
        archived: Boolean = false,
        calendarType: String = "solar",
        repeatUnit: String = "none",
        repeatMode: String = "fixed_schedule",
        repeatInterval: Int = 1,
        anchorMonth: Int? = null,
        anchorDay: Int? = null,
        mode: String = "reminder",
    ) = EventItem(
        id = id,
        title = title,
        categoryId = "c1",
        categoryName = "证件",
        mode = mode,
        nextDueDate = due,
        calendarType = calendarType,
        repeatUnit = repeatUnit,
        repeatMode = repeatMode,
        repeatInterval = repeatInterval,
        anchorMonth = anchorMonth,
        anchorDay = anchorDay,
        leadDays = leadDays,
        archived = archived,
    )

    private fun millis(dateTime: LocalDateTime): Long =
        dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun schedulesAlarmBeforeDueMinusLeadDays() {
        val now = LocalDateTime.of(2026, 12, 1, 10, 0)
        val plan = ReminderPlanner.plan(listOf(event(id = "a", due = "2026-12-20", leadDays = 7)), now)
        assertTrue(plan.notices.isEmpty())
        assertEquals(millis(LocalDateTime.of(2026, 12, 13, 9, 0)), plan.nextTriggerMillis)
    }

    @Test
    fun notifiesInsideLeadWindowAndRecordsKey() {
        val now = LocalDateTime.of(2026, 12, 15, 12, 0)
        val plan = ReminderPlanner.plan(listOf(event(id = "a", due = "2026-12-20", leadDays = 7)), now)
        val notice = plan.notices.single()
        assertEquals("a|2026-12-20", notice.first)
        assertEquals(5, notice.second.daysUntil)
        assertNull(plan.nextTriggerMillis)
    }

    @Test
    fun skipsAlreadyRemindedEvent() {
        val now = LocalDateTime.of(2026, 12, 15, 12, 0)
        val plan = ReminderPlanner.plan(
            listOf(event(id = "a", due = "2026-12-20", leadDays = 7)),
            now,
            reminded = setOf("a|2026-12-20"),
        )
        assertTrue(plan.notices.isEmpty())
        assertNull(plan.nextTriggerMillis)
    }

    @Test
    fun zeroLeadDaysTriggersOnDueDateMorning() {
        val now = LocalDateTime.of(2026, 12, 20, 8, 0)
        val plan = ReminderPlanner.plan(listOf(event(id = "a", due = "2026-12-20", leadDays = 0)), now)
        assertTrue(plan.notices.isEmpty())
        assertEquals(millis(LocalDateTime.of(2026, 12, 20, 9, 0)), plan.nextTriggerMillis)
    }

    @Test
    fun skipsOverdueOneTimeEvent() {
        val now = LocalDateTime.of(2026, 12, 25, 12, 0)
        val plan = ReminderPlanner.plan(listOf(event(id = "a", due = "2026-12-20", leadDays = 7)), now)
        assertTrue(plan.notices.isEmpty())
        assertNull(plan.nextTriggerMillis)
    }

    @Test
    fun skipsRecordEvent() {
        val now = LocalDateTime.of(2026, 12, 15, 12, 0)
        val plan = ReminderPlanner.plan(
            listOf(event(id = "r", due = "2026-12-20", leadDays = 0, mode = "record")),
            now,
        )
        assertTrue(plan.notices.isEmpty())
        assertNull(plan.nextTriggerMillis)
    }

    @Test
    fun skipsArchivedEvent() {
        val now = LocalDateTime.of(2026, 12, 25, 12, 0)
        val plan = ReminderPlanner.plan(listOf(event(id = "a", due = "2026-12-26", archived = true)), now)
        assertTrue(plan.notices.isEmpty())
        assertNull(plan.nextTriggerMillis)
    }

    @Test
    fun annualAnniversaryRollsAndSchedulesNextYear() {
        val now = LocalDateTime.of(2026, 12, 22, 10, 0)
        val plan = ReminderPlanner.plan(
            listOf(
                event(
                    id = "anniv",
                    title = "结婚纪念日",
                    due = "2020-12-28",
                    leadDays = 7,
                    repeatUnit = "year",
                    anchorMonth = 12,
                    anchorDay = 28,
                ),
            ),
            now,
            reminded = setOf("anniv|2026-12-28"),
        )
        assertTrue(plan.notices.isEmpty())
        assertEquals(millis(LocalDateTime.of(2027, 12, 21, 9, 0)), plan.nextTriggerMillis)
    }

    @Test
    fun annualAnniversaryInWindowNotifiesAndSchedulesNextYear() {
        val now = LocalDateTime.of(2026, 12, 22, 10, 0)
        val plan = ReminderPlanner.plan(
            listOf(
                event(
                    id = "anniv",
                    title = "结婚纪念日",
                    due = "2020-12-28",
                    leadDays = 7,
                    repeatUnit = "year",
                    anchorMonth = 12,
                    anchorDay = 28,
                ),
            ),
            now,
        )
        val notice = plan.notices.single()
        assertEquals("anniv|2026-12-28", notice.first)
        assertEquals(6, notice.second.daysUntil)
        assertEquals(millis(LocalDateTime.of(2027, 12, 21, 9, 0)), plan.nextTriggerMillis)
    }
}
