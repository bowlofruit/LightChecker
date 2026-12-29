package com.bowlof.lightchecker.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.di.GlanceWidgetEntryPoint
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.work.SyncScheduleWorker
import dagger.hilt.android.EntryPointAccessors

class OutageGlanceAppWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = EntryPointAccessors.fromApplication(
            context.applicationContext,
            GlanceWidgetEntryPoint::class.java,
        )
        val db = entry.database()
        WidgetSlotAlarmScheduler.scheduleNext(context, db)

        val loader = WidgetDataLoader(
            context = context,
            db = db,
            prefsDataStore = entry.preferencesDataStore(),
        )
        val fontScale = context.resources.configuration.fontScale

        provideContent {
            val widgetPrefs = currentState<Preferences>()
            val showTomorrow = widgetPrefs[SHOW_TOMORROW_KEY] ?: false
            val boundRegion = widgetPrefs[WIDGET_REGION_KEY]
            val boundQueue = widgetPrefs[WIDGET_QUEUE_KEY]
            val refreshNonce = widgetPrefs[REFRESH_NONCE_KEY] ?: 0L
            val currentDay = KyivTime.todayYyyymmdd()

            val dataFlow = remember(boundRegion, boundQueue, currentDay, refreshNonce) {
                loader.observe(
                    boundRegion = boundRegion,
                    boundQueue = boundQueue,
                )
            }
            val appName = context.getString(R.string.app_name)
            val initialData = remember(appName) {
                WidgetDualData(
                    today = WidgetData(
                        cityTitle = appName,
                        queueShort = null,
                        queueFull = null,
                        dayLabelFull = context.getString(R.string.schedule_today),
                        dayLabelShort = context.getString(R.string.widget_today_short),
                        slots = emptyList(),
                    ),
                    tomorrow = WidgetData(
                        cityTitle = appName,
                        queueShort = null,
                        queueFull = null,
                        dayLabelFull = context.getString(R.string.schedule_tomorrow),
                        dayLabelShort = context.getString(R.string.widget_tomorrow_short),
                        slots = emptyList(),
                    ),
                )
            }
            val dualData by dataFlow.collectAsState(initial = initialData)
            OutageWidgetContent(
                data = dualData.forDay(showTomorrow),
                showTomorrow = showTomorrow,
                fontScale = fontScale,
            )
        }
    }

    companion object {
        val WIDGET_REGION_KEY = stringPreferencesKey("widget_region_id")
        val WIDGET_QUEUE_KEY = stringPreferencesKey("widget_queue_id")
        internal val SHOW_TOMORROW_KEY = booleanPreferencesKey("show_tomorrow")
        internal val REFRESH_NONCE_KEY = longPreferencesKey("refresh_nonce")
        internal val TOMORROW_PARAM = ActionParameters.Key<Boolean>("tomorrow")
        internal val DEEP_LINK_REGION_PARAM = ActionParameters.Key<String>(SyncScheduleWorker.EXTRA_REGION)
        internal val DEEP_LINK_QUEUE_PARAM = ActionParameters.Key<String>(SyncScheduleWorker.EXTRA_QUEUE)

        suspend fun refreshAll(context: Context) {
            val manager = GlanceAppWidgetManager(context)
            val nonce = System.currentTimeMillis()
            manager.getGlanceIds(OutageGlanceAppWidget::class.java).forEach { glanceId ->
                updateAppWidgetState(context, glanceId) { prefs ->
                    prefs[REFRESH_NONCE_KEY] = nonce
                }
            }
            OutageGlanceAppWidget().updateAll(context)
        }
    }
}

class ToggleDayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val tomorrow = parameters[OutageGlanceAppWidget.TOMORROW_PARAM] ?: false
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[OutageGlanceAppWidget.SHOW_TOMORROW_KEY] = tomorrow
        }
        OutageGlanceAppWidget().update(context, glanceId)
    }
}
