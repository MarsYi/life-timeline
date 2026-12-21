package com.chenghuang.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.chenghuang.AppContainer
import com.chenghuang.LifeApp
import com.chenghuang.MainActivity
import com.chenghuang.R
import com.chenghuang.data.model.CalendarHighlights
import com.chenghuang.data.model.HolidayItem
import com.chenghuang.data.model.HolidaysResponse
import com.chenghuang.data.model.TimelineItem
import com.chenghuang.data.model.TimelineResponse
import com.chenghuang.ui.components.categoryVisual
import com.chenghuang.util.CalendarHighlightsCalc
import com.chenghuang.util.TIMELINE_ORDER
import com.chenghuang.util.parseDate
import com.chenghuang.util.weekdayOf
import com.chenghuang.util.withEffectiveSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import kotlin.math.abs

data class WidgetSnapshot(
    val events: List<TimelineItem> = emptyList(),
    val highlights: CalendarHighlights = CalendarHighlightsCalc.build(LocalDate.now()),
)

object TimelineWidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refresh(context: Context, onComplete: (() -> Unit)? = null) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                val container = (appContext as? LifeApp)?.container
                val cached = buildCachedSnapshot(container)
                TimelineWidgetRenderer.renderAll(appContext, cached)
                if (container != null) {
                    val fresh = withTimeoutOrNull(8000L) {
                        coroutineScope {
                            val events = async { container.repository.widgetEvents() }
                            val highlights = async {
                                runCatching { container.repository.holidayHighlights().data }.getOrNull()
                            }
                            WidgetSnapshot(
                                events = events.await(),
                                highlights = highlights.await() ?: cached.highlights,
                            )
                        }
                    }
                    if (fresh != null) {
                        TimelineWidgetRenderer.renderAll(appContext, fresh)
                    }
                }
            } catch (_: Throwable) {
                // 小组件始终保留缓存或占位内容，不向外抛异常
            } finally {
                onComplete?.invoke()
            }
        }
    }

    private suspend fun buildCachedSnapshot(container: AppContainer?): WidgetSnapshot {
        val today = LocalDate.now()
        if (container == null) return WidgetSnapshot(highlights = CalendarHighlightsCalc.build(today))
        val cache = container.cacheStore
        val events = cache.getValue<TimelineResponse>("timeline")?.data?.items
            ?.map { it.withEffectiveSchedule(today) }
            ?.filter { !it.archived && it.status != "completed" }
            ?.sortedWith(TIMELINE_ORDER)
            .orEmpty()
        val holidays = mutableListOf<HolidayItem>()
        for (year in listOf(today.year, today.year + 1)) {
            cache.getValue<HolidaysResponse>("holidays_$year")?.data?.items?.let { holidays += it }
        }
        return WidgetSnapshot(events = events, highlights = CalendarHighlightsCalc.build(today, holidays))
    }
}

object TimelineWidgetRenderer {
    fun renderAll(context: Context, snapshot: WidgetSnapshot) {
        val manager = AppWidgetManager.getInstance(context)
        updateProvider(context, manager, TimelineSmallWidgetProvider::class.java, snapshot, large = false)
        updateProvider(context, manager, TimelineLargeWidgetProvider::class.java, snapshot, large = true)
    }

    private fun updateProvider(
        context: Context,
        manager: AppWidgetManager,
        provider: Class<*>,
        snapshot: WidgetSnapshot,
        large: Boolean,
    ) {
        val ids = manager.getAppWidgetIds(ComponentName(context, provider))
        if (ids.isEmpty()) return
        for (id in ids) {
            manager.updateAppWidget(id, buildViews(context, snapshot, large))
        }
    }

    private fun buildViews(context: Context, snapshot: WidgetSnapshot, large: Boolean): RemoteViews {
        val layout = if (large) R.layout.widget_timeline_large else R.layout.widget_timeline_small
        val views = RemoteViews(context.packageName, layout)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

        val today = parseDate(snapshot.highlights.today) ?: LocalDate.now()
        views.setTextViewText(R.id.widget_date, "${today.monthValue}月${today.dayOfMonth}日 · ${weekdayOf(today.toString())}")

        val maxEvents = if (large) 4 else 3
        val events = snapshot.events
            .filter { !it.archived && it.status != "completed" }
            .sortedWith(TIMELINE_ORDER)
            .take(maxEvents)
        views.removeAllViews(R.id.widget_events_container)
        if (events.isEmpty()) {
            addEmptyRow(context, views, R.id.widget_events_container, "暂无临近事件")
        } else {
            for (item in events) {
                val row = RemoteViews(context.packageName, R.layout.widget_event_row)
                val visual = categoryVisual(item.categoryName)
                row.setTextViewText(R.id.widget_event_emoji, visual.emoji)
                row.setTextViewText(R.id.widget_event_title, item.title)
                row.setTextViewText(R.id.widget_event_sub, eventSubtitle(item))
                row.setTextViewText(R.id.widget_event_days, eventDaysText(item))
                row.setTextColor(R.id.widget_event_days, Color.parseColor(statusColorHex(item.status)))
                views.addView(R.id.widget_events_container, row)
            }
        }

        val maxFestivals = if (large) 3 else 2
        val festivals = snapshot.highlights.festivals.take(maxFestivals)
        views.removeAllViews(R.id.widget_holidays_container)
        if (festivals.isEmpty()) {
            addEmptyRow(context, views, R.id.widget_holidays_container, "暂无临近节假日")
        } else {
            for (festival in festivals) {
                val row = RemoteViews(context.packageName, R.layout.widget_holiday_row)
                row.setTextViewText(
                    R.id.widget_holiday_name,
                    if (festival.isHoliday) "${festival.name} · 放假" else festival.name,
                )
                val range = if (!festival.endDate.isNullOrBlank() && festival.endDate != festival.date) {
                    "${monthDayText(festival.date)} ~ ${monthDayText(festival.endDate)}"
                } else {
                    monthDayText(festival.date)
                }
                row.setTextViewText(R.id.widget_holiday_sub, "$range · ${festival.weekday}")
                row.setTextViewText(R.id.widget_holiday_days, daysLabel(festival.daysUntil))
                row.setTextColor(
                    R.id.widget_holiday_days,
                    if (festival.isHoliday) Color.parseColor("#2C5FE8") else Color.parseColor("#B26A00"),
                )
                views.addView(R.id.widget_holidays_container, row)
            }
        }

        if (large) {
            val nextTerm = snapshot.highlights.solarTerms.getOrNull(0)
            val followingTerm = snapshot.highlights.solarTerms.getOrNull(1)
            val solarText = if (nextTerm == null) {
                ""
            } else {
                buildString {
                    append("下一个节气：${nextTerm.name} ${monthDayText(nextTerm.date)} · ${daysLabel(nextTerm.daysUntil)}")
                    if (followingTerm != null) {
                        append("\n之后：${followingTerm.name} ${monthDayText(followingTerm.date)} · ${daysLabel(followingTerm.daysUntil)}")
                    }
                }
            }
            views.setTextViewText(R.id.widget_solar_text, solarText)
            views.setViewVisibility(R.id.widget_solar_text, if (solarText.isBlank()) View.GONE else View.VISIBLE)
        }
        return views
    }

    private fun addEmptyRow(context: Context, views: RemoteViews, containerId: Int, text: String) {
        val row = RemoteViews(context.packageName, R.layout.widget_empty_row)
        row.setTextViewText(R.id.widget_empty_text, text)
        views.addView(containerId, row)
    }

    private fun eventSubtitle(item: TimelineItem): String {
        val date = monthDayText(item.nextDueDate)
        val weekday = weekdayOf(item.nextDueDate)
        val base = if (weekday.isBlank()) date else "$date $weekday"
        return if (item.calendarType == "lunar") "$base · 农历" else base
    }

    private fun eventDaysText(item: TimelineItem): String = when (item.status) {
        "today" -> "今天"
        "overdue" -> {
            val days = abs(item.daysUntil ?: 0)
            if (days == 0) "已逾期" else "逾期${days}天"
        }
        else -> item.daysUntil?.let { if (it == 0) "今天" else "${it}天后" } ?: ""
    }

    private fun statusColorHex(status: String): String = when (status) {
        "overdue" -> "#E5484D"
        "today" -> "#2C5FE8"
        "upcoming" -> "#B26A00"
        else -> "#6B7078"
    }

    private fun daysLabel(days: Int): String = if (days == 0) "今天" else "还有 $days 天"

    private fun monthDayText(date: String): String = if (date.length >= 10) date.substring(5) else date
}
