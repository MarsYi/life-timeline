package com.chenghuang.util

import com.chenghuang.data.model.AiEventDraft
import com.chenghuang.data.model.Category
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.time.LocalDate

data class LunarDateParts(val month: Int, val day: Int, val isLeap: Boolean)

object AiRecordParser {
    private val LUNAR_MONTH_DAY = Regex(
        "(闰)?(正|冬|腊|十一|十二|[一二三四五六七八九十]|\\d{1,2})月" +
            "(初[一二三四五六七八九十]|二十[一二三四五六七八九]?|十[一二三四五六七八九]?|廿[一二三四五六七八九]|三十|\\d{1,2})",
    )

    fun extractLunarDate(text: String): LunarDateParts? {
        val match = LUNAR_MONTH_DAY.find(text) ?: return null
        val month = parseMonth(match.groupValues[2]) ?: return null
        val day = parseDay(match.groupValues[3]) ?: return null
        return LunarDateParts(
            month = month,
            day = day,
            isLeap = match.groupValues[1].isNotEmpty(),
        )
    }

    /** 对模型结果做兜底纠正，避免把农历生日、纪念日误判为一次性记录。 */
    fun refineDraft(draft: AiEventDraft, input: String, today: LocalDate = LocalDate.now()): AiEventDraft {
        var result = draft
        val isAnniversary = input.contains("生日") || input.contains("纪念日")
        if (isAnniversary && result.mode == "record") {
            result = result.copy(
                mode = "reminder",
                leadDays = result.leadDays.takeIf { it > 0 } ?: 7,
                repeatUnit = "year",
                repeatInterval = 1,
                repeatMode = "fixed_schedule",
            )
        }
        val hasLunarHint = listOf("农历", "阴历", "旧历").any { input.contains(it) }
        val lunarDate = if (hasLunarHint) extractLunarDate(input) else null
        if (lunarDate != null && result.mode == "reminder") {
            result = result.copy(
                calendarType = "lunar",
                lunarMonth = lunarDate.month,
                lunarDay = lunarDate.day,
                lunarIsLeap = lunarDate.isLeap,
                date = today.toString(),
                repeatUnit = "year",
                repeatInterval = 1,
                repeatMode = "fixed_schedule",
            )
        }
        return result
    }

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

        fun bool(vararg keys: String): Boolean? {
            for (key in keys) {
                val element = root[key] ?: continue
                if (element is JsonNull) continue
                val primitive = element as? JsonPrimitive ?: continue
                val value = primitive.booleanOrNull
                if (value != null) return value
                val text = primitive.contentOrNull?.trim()?.lowercase()
                if (text in setOf("true", "1", "yes", "是", "闰", "闰月")) return true
                if (text in setOf("false", "0", "no", "否")) return false
            }
            return null
        }

        val mode = when (str("mode")?.lowercase()) {
            "record", "记录" -> "record"
            "reminder", "提醒" -> "reminder"
            else -> "record"
        }
        val rawCalendar = str("calendar_type", "calendarType", "calendar")?.lowercase().orEmpty()
        val wantsLunar = rawCalendar.contains("lunar") || rawCalendar.contains("农历") ||
            rawCalendar.contains("阴历") || rawCalendar.contains("旧历")
        val calendarType = if (mode == "record") "solar" else if (wantsLunar) "lunar" else "solar"

        val title = str("title", "name")?.take(80).orEmpty()
        val rawCategoryId = str("category_id", "categoryId")
        val rawCategoryName = str("category_name", "categoryName", "category")
        val category = categories.firstOrNull { it.id == rawCategoryId }
            ?: categories.firstOrNull { rawCategoryName != null && it.name == rawCategoryName }
            ?: categories.firstOrNull { item ->
                rawCategoryName != null && item.name.isNotBlank() &&
                    (item.name.contains(rawCategoryName) || rawCategoryName.contains(item.name))
            }

        val rawDate = str("date", "next_due_date", "occurred_on", "occurred_at", "lunar_date", "lunarDate")
        val parsedDate = parseDate(rawDate) ?: parseDate(rawDate?.take(10))
        val dateFromText = rawDate?.let { extractLunarDate(it) }

        val lunarMonth = if (calendarType == "lunar") {
            (int("lunar_month", "lunarMonth") ?: dateFromText?.month ?: 1).coerceIn(1, 12)
        } else {
            null
        }
        val lunarDay = if (calendarType == "lunar") {
            (int("lunar_day", "lunarDay") ?: dateFromText?.day ?: 1).coerceIn(1, 30)
        } else {
            null
        }
        val lunarIsLeap = if (calendarType == "lunar") {
            bool("lunar_is_leap", "lunarIsLeap") ?: dateFromText?.isLeap ?: false
        } else {
            false
        }

        val resolvedDate = when {
            calendarType == "lunar" -> today
            mode == "record" -> {
                val date = parsedDate ?: today
                if (date > today) today else date
            }
            else -> parsedDate ?: today
        }

        val leadDays = if (mode == "record") {
            0
        } else {
            (int("lead_days", "leadDays") ?: 7).coerceIn(0, 365)
        }
        val repeatUnit = when {
            mode == "record" -> "none"
            calendarType == "lunar" -> "year"
            else -> normalizeRepeatUnit(str("repeat_unit", "repeatUnit"))
        }
        val repeatInterval = if (mode == "record" || repeatUnit == "none" || calendarType == "lunar") {
            1
        } else {
            (int("repeat_interval", "repeatInterval") ?: 1).coerceIn(1, 999)
        }
        val repeatMode = if (mode == "record" || repeatUnit == "none" || calendarType == "lunar") {
            "fixed_schedule"
        } else {
            normalizeRepeatMode(str("repeat_mode", "repeatMode"))
        }
        val note = str("note", "notes", "remark", "description").orEmpty().take(1000)

        return AiEventDraft(
            title = title,
            categoryId = category?.id,
            mode = mode,
            calendarType = calendarType,
            lunarMonth = lunarMonth,
            lunarDay = lunarDay,
            lunarIsLeap = lunarIsLeap,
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

    private fun parseMonth(raw: String): Int? {
        raw.toIntOrNull()?.let { return it.takeIf { n -> n in 1..12 } }
        return when (raw) {
            "正" -> 1
            "一" -> 1
            "二" -> 2
            "三" -> 3
            "四" -> 4
            "五" -> 5
            "六" -> 6
            "七" -> 7
            "八" -> 8
            "九" -> 9
            "十" -> 10
            "十一", "冬" -> 11
            "十二", "腊" -> 12
            else -> null
        }
    }

    private fun parseDay(raw: String): Int? {
        raw.toIntOrNull()?.let { return it.takeIf { n -> n in 1..30 } }
        return when {
            raw.startsWith("初") -> cnDigit(raw.removePrefix("初"))
            raw.startsWith("廿") -> cnDigit(raw.removePrefix("廿"))?.let { 20 + it }
            raw.startsWith("二十") -> {
                val rest = raw.removePrefix("二十")
                if (rest.isEmpty()) 20 else cnDigit(rest)?.let { 20 + it }
            }
            raw.startsWith("十") -> {
                val rest = raw.removePrefix("十")
                if (rest.isEmpty()) 10 else cnDigit(rest)?.let { 10 + it }
            }
            raw == "三十" -> 30
            else -> null
        }
    }

    private fun cnDigit(raw: String): Int? = when (raw) {
        "一" -> 1
        "二" -> 2
        "三" -> 3
        "四" -> 4
        "五" -> 5
        "六" -> 6
        "七" -> 7
        "八" -> 8
        "九" -> 9
        "十" -> 10
        else -> null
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
