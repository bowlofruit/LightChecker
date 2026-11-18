package com.bowlof.lightchecker.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.state.updateAppWidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber

class OutageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OutageGlanceAppWidget()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WIDGET_PINNED) {
            val appWidgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
            val regionId = intent.getStringExtra(EXTRA_REGION_ID)
            val queueId = intent.getStringExtra(EXTRA_QUEUE_ID)
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                !regionId.isNullOrBlank() &&
                !queueId.isNullOrBlank()
            ) {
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
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_WIDGET_PINNED = "com.bowlof.lightchecker.ACTION_WIDGET_PINNED"
        const val EXTRA_REGION_ID = "extra_region_id"
        const val EXTRA_QUEUE_ID = "extra_queue_id"
    }
}
