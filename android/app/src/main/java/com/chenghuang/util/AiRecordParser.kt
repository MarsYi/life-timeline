package com.chenghuang.util

import com.chenghuang.data.model.AiEventDraft
import com.chenghuang.data.model.Category
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.time.LocalDate

object AiRecordParser {
    fun parse(content: String, categories: List<Category>, today: LocalDate = LocalDate.now()): AiEventDraft {
        val jsonText = extractJsonObject(content)
        val root = runCatching { Json.parseToJsonElement(jsonText) as? JsonObject }.getOrNull()
            ?: throw IllegalArgumentException("不是有效的 JSON 对象")

        fun str(vararg keys: String): String? {
            for (key in keys) {
                val element = root[key] ?: continue
                if (element is JsonNull) continue
                val value = (element as? JsonPrimitive)?.contentOrNull?.trim()
                if (!value.isNullOrBlank() && value != "null") return value
            }
            return null
        }

        fun int(vararg keys: String): Int? {
            for (key in keys) {
                val element = root[key] ?: continue
                if (element is JsonNull) continue
                val primitive = element as? JsonPrimitive ?: continue
                val value = primitive.intOrNull ?: primitive.contentOrNull?.trim()?.toIntOrNull()
                if (value != null) return value
            }
            return null
        }

        val mode = when (str("mode")?.lowercase()) {
            "record", "记录" -> "record"
            "reminder", "提醒" -> "reminder"
            else -> "record"
        }
        val title = str("title", "name")?.take(80).orEmpty()
        val rawCategoryId = str("category_id", "categoryId")
        val rawCategoryName = str("category_name", "categoryName", "category")
        val category = categories.firstOrNull { it.id == rawCategoryId }
            ?: categories.firstOrNull { rawCategoryName != null && it.name == rawCategoryName }
            ?: categories.firstOrNull { item ->
                rawCategoryName != null && item.name.isNotBlank() &&
                    (item.name.contains(rawCategoryName) || rawCategoryName.contains(item.name))
            }

        val rawDate = str("date", "next_due_date", "occurred_on", "occurred_at")
        val parsedDate = parseDate(rawDate) ?: parseDate(rawDate?.take(10))
        val resolvedDate = if (mode == "record") {
            val date = parsedDate ?: today
            if (date > today) today else date
        } else {
            parsedDate ?: today
        }

        val leadDays = if (mode == "record") {
            0
        } else {
            (int("lead_days", "leadDays") ?: 7).coerceIn(0, 365)
        }
        val repeatUnit = if (mode == "record") "none" else normalizeRepeatUnit(str("repeat_unit", "repeatUnit"))
        val repeatInterval = if (mode == "record" || repeatUnit == "none") {
            1
        } else {
            (int("repeat_interval", "repeatInterval") ?: 1).coerceIn(1, 999)
        }
        val repeatMode = if (mode == "record" || repeatUnit == "none") {
            "fixed_schedule"
        } else {
            normalizeRepeatMode(str("repeat_mode", "repeatMode"))
        }
        val note = str("note", "notes", "remark", "description").orEmpty().take(1000)

        return AiEventDraft(
            title = title,
            categoryId = category?.id,
            mode = mode,
            date = resolvedDate.toString(),
            leadDays = leadDays,
            repeatUnit = repeatUnit,
            repeatInterval = repeatInterval,
            repeatMode = repeatMode,
            note = note,
        )
    }

    private fun extractJsonObject(content: String): String {
        var text = content.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .trim()
            if (text.endsWith("```")) text = text.removeSuffix("```").trim()
        }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else text
    }

    private fun normalizeRepeatUnit(raw: String?): String = when (raw?.lowercase()) {
        "day", "daily" -> "day"
        "month", "monthly" -> "month"
        "year", "yearly", "annual" -> "year"
        else -> "none"
    }

    private fun normalizeRepeatMode(raw: String?): String = when (raw?.lowercase()) {
        "after_completion" -> "after_completion"
        else -> "fixed_schedule"
    }
}
