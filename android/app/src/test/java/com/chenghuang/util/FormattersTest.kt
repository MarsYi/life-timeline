package com.chenghuang.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class FormattersTest {
    @Test
    fun statusMetaCoversKnownStatuses() {
        assertEquals("已逾期", statusMeta("overdue").label)
        assertEquals("今天到期", statusMeta("today").label)
        assertEquals("即将到期", statusMeta("upcoming").label)
        assertEquals("未到期", statusMeta("later").label)
        assertEquals("已完成", statusMeta("completed").label)
        assertEquals("预计", statusMeta("projected").label)
        assertEquals("未到期", statusMeta("unknown").label)
    }

    @Test
    fun daysTextFormats() {
        assertEquals("已归档", daysText("completed", -5))
        assertEquals("", daysText("later", null))
        assertEquals("今天", daysText("today", 0))
        assertEquals("3 天后", daysText("upcoming", 3))
        assertEquals("逾期 2 天", daysText("overdue", -2))
        assertEquals("已归档", eventDaysText("later", 3, archived = true))
        assertEquals("今天", eventDaysText("today", 0, archived = false))
    }

    @Test
    fun eventSubtitleUsesLunarWhenPresent() {
        assertEquals("农历腊月初八 · 公历 2026-01-26", eventSubtitle("lunar", "农历腊月初八", "2026-01-26"))
        assertEquals("公历 2026-01-26", eventSubtitle("solar", "农历腊月初八", "2026-01-26"))
        assertEquals("公历 2026-01-26", eventSubtitle("lunar", null, "2026-01-26"))
    }

    @Test
    fun weekdayOfKnownDates() {
        assertEquals("周一", weekdayOf("2024-01-01"))
        assertEquals("周日", weekdayOf("2024-03-10"))
        assertEquals("周六", weekdayOf("2026-12-19"))
        assertEquals("", weekdayOf("not-a-date"))
    }

    @Test
    fun parseDateHandlesInvalid() {
        assertEquals(LocalDate.of(2026, 2, 28), parseDate("2026-02-28"))
        assertNull(parseDate("2026-02-30"))
        assertNull(parseDate(null))
    }

    @Test
    fun monthDayOfPads() {
        assertEquals("02" to "05", monthDayOf("2026-02-05"))
        assertEquals("01" to "01", monthDayOf("bad"))
    }

    @Test
    fun lunarLabels() {
        assertEquals("正月", lunarMonthLabel(1))
        assertEquals("腊月", lunarMonthLabel(12))
        assertEquals("初一", lunarDayLabel(1))
        assertEquals("初十", lunarDayLabel(10))
        assertEquals("十一", lunarDayLabel(11))
        assertEquals("十九", lunarDayLabel(19))
        assertEquals("二十", lunarDayLabel(20))
        assertEquals("廿一", lunarDayLabel(21))
        assertEquals("廿九", lunarDayLabel(29))
        assertEquals("三十", lunarDayLabel(30))
    }

    @Test
    fun repeatLabels() {
        assertEquals("不重复", repeatUnitLabel("none", 1))
        assertEquals("每天", repeatUnitLabel("day", 1))
        assertEquals("每 3 天", repeatUnitLabel("day", 3))
        assertEquals("每 2 个月", repeatUnitLabel("month", 2))
        assertEquals("每 1 年", repeatUnitLabel("year", 1))
    }

    @Test
    fun repeatLabelMatchesServerText() {
        assertEquals("不重复", repeatLabelOf("solar", "none", 1, "fixed_schedule"))
        assertEquals("每天（固定日期）", repeatLabelOf("solar", "day", 1, "fixed_schedule"))
        assertEquals("每 3 天（完成后推进）", repeatLabelOf("solar", "day", 3, "after_completion"))
        assertEquals("每 6 个月（完成后推进）", repeatLabelOf("solar", "month", 6, "after_completion"))
        assertEquals("每年（固定日期）", repeatLabelOf("solar", "year", 1, "fixed_schedule"))
        assertEquals("每年农历", repeatLabelOf("lunar", "year", 1, "fixed_schedule"))
    }

    @Test
    fun daysSinceCountsCalendarDays() {
        val twoDaysAgo = "${LocalDate.now().minusDays(2)}T10:00:00"
        assertEquals(2L, daysSince(twoDaysAgo))
        assertNull(daysSince(null))
        assertNull(daysSince("bad"))
    }
}
