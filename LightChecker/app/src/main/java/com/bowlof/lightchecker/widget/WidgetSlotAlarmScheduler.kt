package com.bowlof.lightchecker.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.domain.time.KyivTime
import timber.log.Timber
import java.time.ZonedDateTime

internal object WidgetSlotAlarmScheduler {

    const val ACTION_WIDGET_SLOT_TICK = "com.bowlof.lightchecker.ACTION_WIDGET_SLOT_TICK"
    private const val REQUEST_CODE = 4042
    private const val MINUTES_PER_DAY = 24 * 60
    private const val FALLBACK_WINDOW_MS = 600_000L

    suspend fun scheduleNext(context: Context, db: LightCheckerDatabase) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val todayDate = KyivTime.localDateNow()
        val todayYmd = KyivTime.toYyyymmdd(todayDate)
        val now = ZonedDateTime.now(KyivTime.zone)
        val nowMinute = now.hour * 60 + now.minute

        val slots = runCatching { db.outageSlotDao().getAllSlotsForDay(todayYmd) }
            .getOrDefault(emptyList())
        val nextMinute = slots
            .flatMap { listOf(it.startMinute, it.endMinute) }
            .filter { it > nowMinute && it < MINUTES_PER_DAY }
            .minOrNull()
            ?: MINUTES_PER_DAY

        val triggerAtMillis = todayDate
            .atStartOfDay(KyivTime.zone)
            .plusMinutes(nextMinute.toLong())
            .plusSeconds(2)
            .toInstant()
            .toEpochMilli()

        val pendingIntent = buildPendingIntent(context)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
            } else {
                alarmManager.setWindow(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    FALLBACK_WINDOW_MS,
                    pendingIntent,
                )
            }
        } catch (e: SecurityException) {
            Timber.w(e, "Exact alarm denied, falling back to inexact alarm")
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent,
            )
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(buildPendingIntent(context))
    }

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, OutageWidgetReceiver::class.java).apply {
            action = ACTION_WIDGET_SLOT_TICK
            setPackage(context.packageName)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
