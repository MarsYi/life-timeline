package com.chenghuang.util

import com.chenghuang.data.model.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AiRecordParserTest {
    private val categories = listOf(
        Category(id = "c-home", name = "家居"),
        Category(id = "c-health", name = "健康"),
        Category(id = "c-car", name = "车辆"),
    )
    private val today = LocalDate.of(2026, 12, 31)

    @Test
    fun parsesRecordFromCodeFencedJson() {
        val content = """
            ```json
            {
              "mode": "record",
              "title": "更换净水器滤芯",
              "category_id": "c-home",
              "date": "2026-12-31",
              "lead_days": 7,
              "repeat_unit": "year",
              "repeat_interval": 1,
              "repeat_mode": "fixed_schedule",
              "note": "型号 RO-400，268 元"
            }
            ```
        """.trimIndent()

        val draft = AiRecordParser.parse(content, categories, today)

        assertEquals("record", draft.mode)
        assertEquals("更换净水器滤芯", draft.title)
        assertEquals("c-home", draft.categoryId)
        assertEquals("2026-12-31", draft.date)
        assertEquals(0, draft.leadDays)
        assertEquals("none", draft.repeatUnit)
        assertEquals(1, draft.repeatInterval)
        assertEquals("fixed_schedule", draft.repeatMode)
        assertEquals("型号 RO-400，268 元", draft.note)
    }

    @Test
    fun clampsFutureRecordDateToToday() {
        val content = """
            {"mode":"record","title":"补牙","category_id":"c-health","date":"2027-01-05"}
        """.trimIndent()

        val draft = AiRecordParser.parse(content, categories, today)

        assertEquals("2026-12-31", draft.date)
        assertEquals(0, draft.leadDays)
    }

    @Test
    fun parsesReminderWithRepeatAndCategoryNameFallback() {
        val content = """
            好的，结果如下：
            {"mode":"reminder","title":"车险到期","category_name":"车辆","date":"2027-03-15","lead_days":15,"repeat_unit":"year","repeat_interval":1,"repeat_mode":"fixed_schedule","note":""}
        """.trimIndent()

        val draft = AiRecordParser.parse(content, categories, today)

        assertEquals("reminder", draft.mode)
        assertEquals("c-car", draft.categoryId)
        assertEquals("2027-03-15", draft.date)
        assertEquals(15, draft.leadDays)
        assertEquals("year", draft.repeatUnit)
        assertEquals("fixed_schedule", draft.repeatMode)
    }

    @Test
    fun parsesLunarReminder() {
        val content = """
            {"mode":"reminder","title":"爸爸生日","category_id":"","calendar_type":"lunar","lunar_month":7,"lunar_day":2,"lunar_is_leap":false,"date":"2026-12-31","lead_days":7,"repeat_unit":"year","repeat_interval":1,"repeat_mode":"fixed_schedule","note":""}
        """.trimIndent()

        val draft = AiRecordParser.parse(content, categories, today)

        assertEquals("reminder", draft.mode)
        assertEquals("lunar", draft.calendarType)
        assertEquals(7, draft.lunarMonth)
        assertEquals(2, draft.lunarDay)
        assertEquals(false, draft.lunarIsLeap)
        assertEquals("year", draft.repeatUnit)
        assertEquals("fixed_schedule", draft.repeatMode)
        assertEquals("2026-12-31", draft.date)
    }

    @Test
    fun extractsLunarDateFromChineseText() {
        val parts = AiRecordParser.extractLunarDate("我爸农历生日七月初二")
        assertEquals(LunarDateParts(7, 2, false), parts)
        assertEquals(LunarDateParts(12, 23, false), AiRecordParser.extractLunarDate("腊月廿三"))
        assertEquals(LunarDateParts(1, 1, true), AiRecordParser.extractLunarDate("闰正月初一"))
    }

    @Test
    fun refineDraftConvertsRecordBirthdayToLunarReminder() {
        val draft = AiRecordParser.parse(
            """{"mode":"record","title":"爸爸农历生日","date":"2026-12-31","lead_days":0,"repeat_unit":"none"}""",
            categories,
            today,
        )

        val refined = AiRecordParser.refineDraft(draft, "记录我爸农历生日七月初二", today)

        assertEquals("reminder", refined.mode)
        assertEquals("lunar", refined.calendarType)
        assertEquals(7, refined.lunarMonth)
        assertEquals(2, refined.lunarDay)
        assertEquals("year", refined.repeatUnit)
        assertEquals("fixed_schedule", refined.repeatMode)
        assertEquals(7, refined.leadDays)
    }

    @Test
    fun unknownCategoryBecomesNull() {
        val content = """
            {"mode":"record","title":"杂事","category_id":"missing","date":"2026-12-30"}
        """.trimIndent()

        val draft = AiRecordParser.parse(content, categories, today)

        assertNull(draft.categoryId)
        assertEquals("2026-12-30", draft.date)
    }
}
