package com.bowlof.lightchecker.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.data.reminder.ReminderPreferences
import com.bowlof.lightchecker.di.GlanceWidgetEntryPoint
import com.bowlof.lightchecker.domain.reminder.OutageReminderCalculator
import com.bowlof.lightchecker.domain.reminder.ReminderEvent
import com.bowlof.lightchecker.domain.reminder.ReminderLocation
import com.bowlof.lightchecker.domain.reminder.ReminderSlot
import com.bowlof.lightchecker.domain.time.KyivTime
import dagger.hilt.android.EntryPointAccessors
import timber.log.Timber
import java.time.Clock

internal object OutageReminderScheduler {

    const val ACTION_OUTAGE_REMINDER = "com.bowlof.lightchecker.ACTION_OUTAGE_REMINDER"
    private const val REQUEST_CODE = 5042

    suspend fun reschedule(context: Context, clock: Clock = Clock.system(KyivTime.zone)) {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            GlanceWidgetEntryPoint::class.java,
        )
        val db = entryPoint.database()
        val prefs = ReminderPreferences(entryPoint.preferencesDataStore())
        reschedule(context, db, prefs, clock)
    }

    suspend fun reschedule(
        context: Context,
        db: LightCheckerDatabase,
        prefs: ReminderPreferences,
        clock: Clock = Clock.system(KyivTime.zone),
    ) {
        val nowMillis = clock.millis()
        prefs.pruneDeliveredKeys(nowMillis)

        val leadTime = prefs.getLeadTime()
        if (!leadTime.isEnabled) {
            cancel(context)
            return
        }

        val events = loadEvents(db, prefs, clock)
        val nextEvent = OutageReminderCalculator.selectFutureToSchedule(events, nowMillis)
        if (nextEvent == null) {
            cancel(context)
            return
        }
        scheduleAlarm(context, nextEvent.triggerAtMillis)
    }

    suspend fun loadEvents(
        db: LightCheckerDatabase,
        prefs: ReminderPreferences,
        clock: Clock = Clock.system(KyivTime.zone),
    ): List<ReminderEvent> {
        val leadTime = prefs.getLeadTime()
        if (!leadTime.isEnabled) return emptyList()

        val locations = db.savedLocationDao().getAllSnapshot().map { entity ->
            ReminderLocation(
                id = entity.id,
                regionId = entity.regionId,
                queueId = entity.queueId,
                cityDisplayName = entity.cityDisplayName,
                queueDisplayName = entity.queueDisplayName,
                notificationsEnabled = entity.notificationsEnabled,
            )
        }
        if (locations.none { it.notificationsEnabled }) return emptyList()

        val todayYmd = KyivTime.todayYyyymmdd(clock)
        val tomorrowYmd = KyivTime.tomorrowYyyymmdd(clock)
        val slotDao = db.outageSlotDao()
        val todaySlots = slotDao.getAllSlotsForDay(todayYmd).map { it.toReminderSlot() }
        val tomorrowSlots = slotDao.getAllSlotsForDay(tomorrowYmd).map { it.toReminderSlot() }
        val delivered = prefs.getDeliveredKeys()

        return OutageReminderCalculator.computeEvents(
            locations = locations,
            todaySlots = todaySlots,
            tomorrowSlots = tomorrowSlots,
            leadTime = leadTime,
            deliveredKeys = delivered,
            clock = clock,
        )
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(buildPendingIntent(context))
    }

    private fun scheduleAlarm(context: Context, triggerAtMillis: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildPendingIntent(context)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
            }
        } catch (e: SecurityException) {
            Timber.w(e, "Exact alarm denied for reminder, falling back to inexact alarm")
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent,
            )
        }
    }

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, OutageReminderReceiver::class.java).apply {
            action = ACTION_OUTAGE_REMINDER
            setPackage(context.packageName)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun com.bowlof.lightchecker.data.local.db.OutageSlotEntity.toReminderSlot() =
        ReminderSlot(
            regionId = regionId,
            queueId = queueId,
            effectiveDateYyyymmdd = effectiveDateYyyymmdd,
            startMinute = startMinute,
            endMinute = endMinute,
        )
}
