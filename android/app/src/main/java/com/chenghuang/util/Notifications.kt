package com.chenghuang.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.chenghuang.MainActivity
import com.chenghuang.R

object Notifications {
    const val CHANNEL_REMINDER = "timeline_reminders"
    private const val TEST_NOTIFICATION_ID = 1001
    private const val REMINDER_NOTIFICATION_ID = 1002

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_REMINDER,
            "事件提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "事件到期提醒与测试通知"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun areEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun notifyTest(context: Context): Boolean {
        if (!hasPermission(context) || !areEnabled(context)) return false
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = "测试通知：如果看到这条消息，说明系统通知可以正常显示。"
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("人生时间线")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(TEST_NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    fun notifyReminders(context: Context, notices: List<ReminderNotice>): Boolean {
        if (notices.isEmpty()) return false
        if (!hasPermission(context) || !areEnabled(context)) return false
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val single = notices.singleOrNull()
        val title = if (single != null) {
            if (single.daysUntil <= 0) {
                "「${single.title}」今天到期"
            } else {
                "「${single.title}」还有 ${single.daysUntil} 天到期"
            }
        } else {
            "人生时间线 · ${notices.size} 个事件临近到期"
        }
        val lines = notices.map { n ->
            val whenText = if (n.daysUntil <= 0) "今天到期" else "还有 ${n.daysUntil} 天到期"
            val cat = if (n.categoryName.isBlank()) "" else "（${n.categoryName}）"
            "${n.title}$cat：$whenText（${formatReminderDate(n.dueDate)}）"
        }
        val contentText = if (single != null) {
            val date = formatReminderDate(single.dueDate)
            if (single.categoryName.isBlank()) "到期日 $date" else "${single.categoryName} · 到期日 $date"
        } else {
            lines.first()
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(REMINDER_NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    private fun formatReminderDate(isoDate: String): String {
        val date = parseDate(isoDate) ?: return isoDate
        return "${date.monthValue}月${date.dayOfMonth}日"
    }
}
