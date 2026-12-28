package com.bowlof.lightchecker.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.state.updateAppWidgetState
import com.bowlof.lightchecker.di.GlanceWidgetEntryPoint
import com.bowlof.lightchecker.reminder.OutageReminderScheduler
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber

class OutageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OutageGlanceAppWidget()

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        when {
            action == ACTION_WIDGET_PINNED -> {
                handlePinnedWidget(context, intent)
                return
            }

            isRefreshAction(action) -> {
                refreshAllWidgets(context)
                return
            }
        }
        super.onReceive(context, intent)
    }

    private fun isRefreshAction(action: String?): Boolean {
        val isExactAlarmPermChanged = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        return action == WidgetSlotAlarmScheduler.ACTION_WIDGET_SLOT_TICK ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_DATE_CHANGED ||
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            isExactAlarmPermChanged
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetSlotAlarmScheduler.cancel(context)
    }

    private fun handlePinnedWidget(context: Context, intent: Intent) {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        val regionId = intent.getStringExtra(EXTRA_REGION_ID)
        val queueId = intent.getStringExtra(EXTRA_QUEUE_ID)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID ||
            regionId.isNullOrBlank() ||
            queueId.isNullOrBlank()
        ) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val manager = GlanceAppWidgetManager(context)
                val glanceId = manager.getGlanceIdBy(appWidgetId)
                updateAppWidgetState(context, glanceId) { prefs ->
                    prefs[OutageGlanceAppWidget.WIDGET_REGION_KEY] = regionId
                    prefs[OutageGlanceAppWidget.WIDGET_QUEUE_KEY] = queueId
                }
                OutageGlanceAppWidget().update(context, glanceId)
            } catch (e: Exception) {
                Timber.w(e, "Failed to bind pinned widget %d", appWidgetId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun refreshAllWidgets(context: Context) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching { OutageReminderScheduler.reschedule(context) }
                    .onFailure { Timber.w(it, "Failed to reschedule reminders on system broadcast") }
                val db = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    GlanceWidgetEntryPoint::class.java,
                ).database()
                WidgetSlotAlarmScheduler.scheduleNext(context, db)
                OutageGlanceAppWidget.refreshAll(context)
            } catch (e: Exception) {
                Timber.w(e, "Failed to refresh widgets on time tick")
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_PINNED = "com.bowlof.lightchecker.ACTION_WIDGET_PINNED"
        const val EXTRA_REGION_ID = "extra_region_id"
        const val EXTRA_QUEUE_ID = "extra_queue_id"
    }
}
