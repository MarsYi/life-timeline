package com.chenghuang.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val WEEKDAYS = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

data class StatusMeta(val label: String, val color: Long)

fun statusMeta(status: String): StatusMeta = when (status) {
    "overdue" -> StatusMeta("已逾期", 0xFFE5484D)
    "today" -> StatusMeta("今天到期", 0xFF17181A)
    "upcoming" -> StatusMeta("即将到期", 0xFFB26A00)
    "later" -> StatusMeta("未到期", 0xFF9AA0A8)
    "completed" -> StatusMeta("已完成", 0xFF12805C)
    "projected" -> StatusMeta("预计", 0xFFC4C7CC)
    "recorded" -> StatusMeta("已记录", 0xFF12805C)
    else -> StatusMeta("未到期", 0xFF9AA0A8)
}

fun daysText(status: String, daysUntil: Int?): String {
    if (status == "completed") return "已归档"
    if (status == "recorded") return "仅记录"
    if (daysUntil == null) return ""
    return when {
        daysUntil == 0 -> "今天"
        daysUntil > 0 -> "$daysUntil 天后"
        else -> "逾期 ${-daysUntil} 天"
    }
}

fun eventDaysText(status: String, daysUntil: Int?, archived: Boolean): String {
    if (archived) return "已归档"
    return daysText(status, daysUntil)
}

fun eventSubtitle(calendarType: String, lunarLabel: String?, nextDueDate: String): String {
    if (calendarType == "lunar" && !lunarLabel.isNullOrBlank()) {
        return "$lunarLabel · 公历 $nextDueDate"
    }
    return "公历 $nextDueDate"
}

fun weekdayOf(dateStr: String): String {
    return runCatching {
        WEEKDAYS[LocalDate.parse(dateStr).dayOfWeek.ordinal]
    }.getOrDefault("")
}

fun parseDate(dateStr: String?): LocalDate? = runCatching { LocalDate.parse(dateStr) }.getOrNull()

fun todayStr(): String = LocalDate.now().toString()

fun daysSince(dateTimeStr: String?): Long? {
    val d = runCatching { LocalDateTime.parse(dateTimeStr?.take(19)).toLocalDate() }.getOrNull() ?: return null
    return java.time.temporal.ChronoUnit.DAYS.between(d, LocalDate.now())
}

fun fmtDateTime(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return runCatching {
        LocalDateTime.parse(value.take(19)).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }.getOrElse { value }
}

fun monthDayOf(dateStr: String): Pair<String, String> {
    return runCatching {
        val d = LocalDate.parse(dateStr)
        "%02d".format(d.monthValue) to "%02d".format(d.dayOfMonth)
    }.getOrElse { "01" to "01" }
}

fun weekHeaderLabels(): List<String> = listOf("一", "二", "三", "四", "五", "六", "日")

fun DayOfWeek.toMondayIndex(): Int = ordinal

fun lunarMonthLabel(month: Int): String =
    listOf("正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月")
        .getOrElse(month - 1) { "$month 月" }

fun lunarDayLabel(day: Int): String {
    val digits = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十")
    return when {
        day in 1..10 -> "初" + digits[day - 1]
        day in 11..19 -> "十" + digits[day - 11]
        day == 20 -> "二十"
        day in 21..29 -> "廿" + digits[day - 21]
        day == 30 -> "三十"
        else -> "$day"
    }
}

fun repeatUnitLabel(unit: String, interval: Int): String = when (unit) {
    "day" -> if (interval == 1) "每天" else "每 $interval 天"
    "month" -> "每 $interval 个月"
    "year" -> "每 $interval 年"
    else -> "不重复"
}

fun repeatLabelOf(calendarType: String, unit: String, interval: Int, mode: String): String {
    if (unit == "none") return "不重复"
    val n = interval.coerceAtLeast(1)
    val base = when (unit) {
        "day" -> if (n == 1) "每天" else "每 $n 天"
        "month" -> if (n == 1) "每月" else "每 $n 个月"
        "year" -> if (n == 1) "每年" else "每 $n 年"
        else -> "每 $n $unit"
    }
    return when {
        calendarType == "lunar" -> "${base}农历"
        mode == "after_completion" -> "$base（完成后推进）"
        else -> "$base（固定日期）"
    }
}
