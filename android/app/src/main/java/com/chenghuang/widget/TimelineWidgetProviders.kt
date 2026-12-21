package com.chenghuang.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

abstract class BaseTimelineWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        TimelineWidgetUpdater.refresh(context) {
            runCatching { pending.finish() }
        }
    }
}

class TimelineSmallWidgetProvider : BaseTimelineWidgetProvider()

class TimelineLargeWidgetProvider : BaseTimelineWidgetProvider()
