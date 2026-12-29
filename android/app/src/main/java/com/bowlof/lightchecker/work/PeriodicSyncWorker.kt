package com.bowlof.lightchecker.work

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.data.messaging.FirebaseTopicManager
import com.bowlof.lightchecker.domain.repository.ScheduleRepository
import com.bowlof.lightchecker.widget.OutageGlanceAppWidget
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import timber.log.Timber

@HiltWorker
class PeriodicSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val database: LightCheckerDatabase,
    private val scheduleRepository: ScheduleRepository,
    private val topicManager: FirebaseTopicManager,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            runCatching { topicManager.syncSubscriptionsAfterDataChange() }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    Timber.w(error, "Failed to sync FCM topics in PeriodicSyncWorker")
                }

            val places = database.savedLocationDao().getAllSnapshot()
            val pairs = places.map { it.regionId to it.queueId }.distinct()
            val changed = scheduleRepository.refreshSchedules(pairs)

            database.syncHistoryDao().pruneOldEntries()
            database.syncEventDao().pruneOldEntries()

            if (!changed) {
                runCatching { OutageGlanceAppWidget().updateAll(applicationContext) }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        Timber.w(error, "Failed to refresh widgets in PeriodicSyncWorker")
                    }
            }

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "PeriodicSyncWorker attempt=%s", runAttemptCount)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "periodic_schedule_sync"
    }
}
