package com.bowlof.lightchecker

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.BackoffPolicy
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.bowlof.lightchecker.data.messaging.FirebaseTopicManager
import com.bowlof.lightchecker.di.GlanceWidgetEntryPoint
import com.bowlof.lightchecker.domain.repository.AppUpdateRepository
import com.bowlof.lightchecker.reminder.OutageReminderScheduler
import com.bowlof.lightchecker.widget.OutageGlanceAppWidget
import com.bowlof.lightchecker.widget.WidgetSlotAlarmScheduler
import com.bowlof.lightchecker.work.PeriodicSyncWorker
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.Lazy
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class LightCheckerApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var topicManager: Lazy<FirebaseTopicManager>

    @Inject
    lateinit var appUpdateRepository: Lazy<AppUpdateRepository>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_USER_PRESENT) return
            appScope.launch {
                runCatching {
                    val db = EntryPointAccessors.fromApplication(
                        context.applicationContext,
                        GlanceWidgetEntryPoint::class.java,
                    ).database()
                    WidgetSlotAlarmScheduler.scheduleNext(context, db)
                    OutageGlanceAppWidget.refreshAll(context)
                }.onFailure { Timber.w(it, "widget update on unlock") }
            }
        }
    }

    override fun onCreate() {
        StartupMetrics.markProcessStartIfUnset()
        super.onCreate()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
            Timber.tag("NFR").d("app_onCreate_elapsedRealtimeMs=%d", SystemClock.elapsedRealtime())
        }
        runCatching {
            FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = !BuildConfig.DEBUG
        }.onFailure { Timber.d(it, "Crashlytics init skipped") }
        createNotificationChannel()
        schedulePeriodicSync()
        registerUnlockReceiver()
        appScope.launch {
            runCatching { appUpdateRepository.get().cleanupOldApks() }
                .onFailure { Timber.w(it, "old apk cleanup") }
        }
        appScope.launch {
            runCatching { OutageReminderScheduler.reschedule(this@LightCheckerApplication) }
                .onFailure { Timber.w(it, "initial reminder schedule") }
        }
        appScope.launch {
            runCatching {
                if (FirebaseApp.getApps(this@LightCheckerApplication).isNotEmpty()) {
                    topicManager.get().syncSubscriptionsAfterDataChange()
                }
            }.onFailure { Timber.w(it, "initial topic sync") }
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    private fun registerUnlockReceiver() {
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun schedulePeriodicSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<PeriodicSyncWorker>(1, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            PeriodicSyncWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = getString(R.string.notification_channel_description)
        }
        val reminderChannel = NotificationChannel(
            REMINDER_NOTIFICATION_CHANNEL_ID,
            getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = getString(R.string.reminder_channel_description)
        }
        manager.createNotificationChannel(channel)
        manager.createNotificationChannel(reminderChannel)
    }

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "schedule_updates"
        const val REMINDER_NOTIFICATION_CHANNEL_ID = "outage_reminders"
    }
}
