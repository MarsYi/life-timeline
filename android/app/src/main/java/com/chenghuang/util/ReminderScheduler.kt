package com.chenghuang.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.chenghuang.data.model.EventItem
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDateTime

object ReminderScheduler {
    const val ACTION_REMINDER_CHECK = "com.chenghuang.action.REMINDER_CHECK"
    private const val EVENTS_FILE = "reminder_events.json"
    private const val STATE_PREFS = "lt_reminder_state"
    private const val KEY_REMINDED = "reminded_due_keys"
    private const val REQUEST_CODE = 2001
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun saveEventsAndReschedule(context: Context, events: List<EventItem>) {
        val app = context.applicationContext
        runCatching {
            val active = events.filter { !it.archived }
            val file = eventsFile(app)
            if (active.isEmpty()) file.delete() else file.writeText(json.encodeToString(active))
        }
        reschedule(app)
    }

    fun reschedule(context: Context) {
        val app = context.applicationContext
        runCatching {
            val events = loadEvents(app)
            val prefs = app.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            val reminded = prefs.getStringSet(KEY_REMINDED, emptySet())?.toMutableSet() ?: mutableSetOf()
            val plan = ReminderPlanner.plan(events, LocalDateTime.now(), reminded)
            val sent = plan.notices.isNotEmpty() &&
                Notifications.notifyReminders(app, plan.notices.map { it.second })
            if (sent) {
                plan.notices.forEach { reminded += it.first }
                prefs.edit().putStringSet(KEY_REMINDED, reminded).apply()
            }
            scheduleAlarm(app, plan.nextTriggerMillis)
        }
    }

    fun clear(context: Context) {
        val app = context.applicationContext
        runCatching { eventsFile(app).delete() }
        runCatching { app.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE).edit().clear().apply() }
        runCatching {
            val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pending = alarmPendingIntent(app)
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    private fun eventsFile(app: Context) = File(app.filesDir, EVENTS_FILE)

    private fun loadEvents(app: Context): List<EventItem> = runCatching {
        val file = eventsFile(app)
        if (!file.exists()) emptyList() else json.decodeFromString<List<EventItem>>(file.readText())
    }.getOrDefault(emptyList())

    private fun scheduleAlarm(app: Context, triggerMillis: Long?) {
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = alarmPendingIntent(app)
        if (triggerMillis == null) {
            alarmManager.cancel(pending)
            return
        }
        if (alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
        }
    }

    private fun alarmPendingIntent(app: Context): PendingIntent {
        val intent = Intent(app, ReminderReceiver::class.java).setAction(ACTION_REMINDER_CHECK)
        return PendingIntent.getBroadcast(
            app,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
