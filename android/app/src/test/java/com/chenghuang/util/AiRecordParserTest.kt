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
    fun unknownCategoryBecomesNull() {
        val content = """
            {"mode":"record","title":"杂事","category_id":"missing","date":"2026-12-30"}
        """.trimIndent()

        val draft = AiRecordParser.parse(content, categories, today)

        assertNull(draft.categoryId)
        assertEquals("2026-12-30", draft.date)
    }
}
