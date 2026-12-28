package com.bowlof.lightchecker.reminder

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bowlof.lightchecker.LightCheckerApplication
import com.bowlof.lightchecker.MainActivity
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.data.reminder.ReminderPreferences
import com.bowlof.lightchecker.di.GlanceWidgetEntryPoint
import com.bowlof.lightchecker.domain.reminder.OutageReminderCalculator
import com.bowlof.lightchecker.domain.reminder.ReminderEvent
import com.bowlof.lightchecker.domain.reminder.ReminderEventType
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.work.SyncScheduleWorker
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock

class OutageReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != OutageReminderScheduler.ACTION_OUTAGE_REMINDER) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handleReminderTick(context)
            } catch (e: Exception) {
                Timber.w(e, "Failed to handle outage reminder tick")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleReminderTick(context: Context) {
        val clock = Clock.system(KyivTime.zone)
        val nowMillis = clock.millis()
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            GlanceWidgetEntryPoint::class.java,
        )
        val db = entryPoint.database()
        val prefs = ReminderPreferences(entryPoint.preferencesDataStore())

        val events = OutageReminderScheduler.loadEvents(db, prefs, clock)
        val dueEvents = OutageReminderCalculator.selectDueForDelivery(events, nowMillis)
        if (dueEvents.isNotEmpty()) {
            val canNotify = hasNotificationPermission(context)
            if (canNotify) {
                dueEvents.forEach { postNotification(context, it) }
            }
            val delivered = dueEvents.mapTo(mutableSetOf()) {
                OutageReminderCalculator.encodeDeliveredKey(it)
            }
            prefs.markDeliveredAndPrune(delivered, nowMillis)
        } else {
            prefs.pruneDeliveredKeys(nowMillis)
        }

        OutageReminderScheduler.reschedule(context, db, prefs, clock)
    }

    private fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    private fun postNotification(context: Context, event: ReminderEvent) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(SyncScheduleWorker.EXTRA_REGION, event.regionId)
            putExtra(SyncScheduleWorker.EXTRA_QUEUE, event.queueId)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val notificationId = OutageReminderCalculator.notificationIdFor(
            event.eventKey,
            NOTIFICATION_ID_BASE,
        )
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val titleRes = if (event.type == ReminderEventType.OUTAGE) {
            R.string.reminder_notification_outage_title
        } else {
            R.string.reminder_notification_restoration_title
        }
        val bodyRes = if (event.type == ReminderEventType.OUTAGE) {
            R.string.reminder_notification_outage_body
        } else {
            R.string.reminder_notification_restoration_body
        }
        val notification = NotificationCompat.Builder(
            context,
            LightCheckerApplication.REMINDER_NOTIFICATION_CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(titleRes))
            .setContentText(
                context.getString(
                    bodyRes,
                    event.cityDisplayName,
                    event.queueDisplayName,
                    event.eventTimeLabel,
                ),
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }.onFailure { Timber.w(it, "Failed to post reminder notification id=%d", notificationId) }
    }

    companion object {
        private const val NOTIFICATION_ID_BASE = 2000
    }
}
