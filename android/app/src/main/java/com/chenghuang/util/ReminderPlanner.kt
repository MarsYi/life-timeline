package com.chenghuang.util

import com.chenghuang.data.model.EventItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class ReminderNotice(
    val title: String,
    val categoryName: String = "",
    val dueDate: String = "",
    val daysUntil: Int = 0,
)

data class ReminderPlan(
    val notices: List<Pair<String, ReminderNotice>> = emptyList(),
    val nextTriggerMillis: Long? = null,
)

object ReminderPlanner {
    val REMIND_TIME: LocalTime = LocalTime.of(9, 0)

    fun plan(
        events: List<EventItem>,
        now: LocalDateTime = LocalDateTime.now(),
        reminded: Set<String> = emptySet(),
    ): ReminderPlan {
        val today = now.toLocalDate()
        val zone = ZoneId.systemDefault()
        val notices = mutableListOf<Pair<String, ReminderNotice>>()
        var nextTrigger: Long? = null

        for (event in events) {
            if (event.archived || event.mode == "record") continue
            val effective = parseDate(
                EventRules.effectiveDueDate(
                    nextDueDate = event.nextDueDate,
                    archived = event.archived,
                    calendarType = event.calendarType,
                    repeatUnit = event.repeatUnit,
                    repeatMode = event.repeatMode,
                    repeatInterval = event.repeatInterval,
                    anchorMonth = event.anchorMonth,
                    anchorDay = event.anchorDay,
                    today = today,
                ),
            ) ?: continue
            val lead = event.leadDays.coerceIn(0, 365).toLong()
            val annualFixed = event.calendarType != "lunar" &&
                event.repeatUnit == "year" &&
                event.repeatMode == "fixed_schedule"

            var due: LocalDate? = effective
            var guard = 0
            while (due != null && guard < 5) {
                guard += 1
                val trigger = LocalDateTime.of(due.minusDays(lead), REMIND_TIME)
                val triggerMillis = trigger.atZone(zone).toInstant().toEpochMilli()
                if (trigger.isAfter(now)) {
                    if (nextTrigger == null || triggerMillis < nextTrigger) nextTrigger = triggerMillis
                    break
                }
                if (!due.isBefore(today)) {
                    val key = "${event.id}|$due"
                    if (key !in reminded && notices.none { it.first == key }) {
                        notices += key to ReminderNotice(
                            title = event.title,
                            categoryName = event.categoryName,
                            dueDate = due.toString(),
                            daysUntil = ChronoUnit.DAYS.between(today, due).toInt(),
                        )
                    }
                }
                due = if (annualFixed) {
                    EventRules.addYears(
                        due,
                        event.repeatInterval.coerceAtLeast(1),
                        event.anchorMonth,
                        event.anchorDay,
                    )
                } else {
                    null
                }
            }
        }
        return ReminderPlan(notices, nextTrigger)
    }
}
