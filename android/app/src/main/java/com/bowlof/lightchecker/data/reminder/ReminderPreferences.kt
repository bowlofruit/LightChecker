package com.bowlof.lightchecker.data.reminder

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.bowlof.lightchecker.domain.model.ReminderLeadTime
import com.bowlof.lightchecker.domain.reminder.OutageReminderCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    val leadTime: Flow<ReminderLeadTime> = dataStore.data
        .map { leadTimeFromPreferences(it) }
        .distinctUntilChanged()

    suspend fun getLeadTime(): ReminderLeadTime = leadTimeFromPreferences(dataStore.data.first())

    suspend fun setLeadTime(value: ReminderLeadTime) {
        dataStore.edit { it[LEAD_TIME_MINUTES_KEY] = value.minutes }
    }

    suspend fun getDeliveredKeys(): Set<String> =
        dataStore.data.first()[DELIVERED_KEYS_KEY].orEmpty()

    suspend fun markDeliveredAndPrune(newEntries: Set<String>, nowMillis: Long) {
        dataStore.edit { prefs ->
            val current = prefs[DELIVERED_KEYS_KEY].orEmpty()
            val merged = OutageReminderCalculator.pruneDeliveredKeys(current + newEntries, nowMillis)
            prefs[DELIVERED_KEYS_KEY] = merged
        }
    }

    suspend fun pruneDeliveredKeys(nowMillis: Long) {
        dataStore.edit { prefs ->
            val current = prefs[DELIVERED_KEYS_KEY].orEmpty()
            val pruned = OutageReminderCalculator.pruneDeliveredKeys(current, nowMillis)
            if (pruned != current) {
                prefs[DELIVERED_KEYS_KEY] = pruned
            }
        }
    }

    companion object {
        val LEAD_TIME_MINUTES_KEY = intPreferencesKey("outage_reminder_lead_minutes")
        val DELIVERED_KEYS_KEY = stringSetPreferencesKey("outage_reminder_delivered_keys")

        fun leadTimeFromPreferences(prefs: Preferences): ReminderLeadTime =
            ReminderLeadTime.fromMinutes(prefs[LEAD_TIME_MINUTES_KEY] ?: ReminderLeadTime.OFF.minutes)
    }
}
