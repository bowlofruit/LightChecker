package com.bowlof.lightchecker.data.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdatePreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    suspend fun getLastCheckAtMillis(): Long =
        dataStore.data.first()[LAST_UPDATE_CHECK_MILLIS] ?: 0L

    suspend fun setLastCheckAtMillis(epochMillis: Long) {
        dataStore.edit { it[LAST_UPDATE_CHECK_MILLIS] = epochMillis }
    }

    companion object {
        val LAST_UPDATE_CHECK_MILLIS = longPreferencesKey("last_update_check_millis")
    }
}
