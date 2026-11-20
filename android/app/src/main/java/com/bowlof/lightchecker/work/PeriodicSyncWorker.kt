package com.bowlof.lightchecker.work

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.appwidget.updateAll
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.data.messaging.FirebaseTopicManager
import com.bowlof.lightchecker.domain.repository.ScheduleRepository
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.widget.OutageGlanceAppWidget
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import timber.log.Timber

@HiltWorker
class PeriodicSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val database: LightCheckerDatabase,
    private val scheduleRepository: ScheduleRepository,
    private val topicManager: FirebaseTopicManager,
    private val preferences: DataStore<Preferences>,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            runCatching { topicManager.syncSubscriptionsAfterDataChange() }

            val places = database.savedLocationDao().getAllSnapshot()
            val pairs = places.map { it.regionId to it.queueId }.distinct()
            val changed = scheduleRepository.refreshSchedules(pairs)

            database.syncHistoryDao().pruneOldEntries()
            database.syncEventDao().pruneOldEntries()

            val today = KyivTime.todayYyyymmdd()
            val lastWidgetDay = preferences.data.first()[LAST_WIDGET_DAY_KEY]
            if (lastWidgetDay != today) {
                preferences.edit { it[LAST_WIDGET_DAY_KEY] = today }
                if (!changed) {
                    runCatching { OutageGlanceAppWidget().updateAll(applicationContext) }
                }
            }

            Result.success()
        } catch (e: Exception) {
            Timber.w(e, "PeriodicSyncWorker attempt=%s", runAttemptCount)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "periodic_schedule_sync"
        private val LAST_WIDGET_DAY_KEY = longPreferencesKey("last_widget_sync_day")
    }
}
