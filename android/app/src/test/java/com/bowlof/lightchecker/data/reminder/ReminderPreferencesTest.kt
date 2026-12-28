package com.bowlof.lightchecker.data.reminder

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.bowlof.lightchecker.domain.model.ReminderLeadTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReminderPreferencesTest {

    private fun createPrefs(): ReminderPreferences =
        ReminderPreferences(FakePreferencesDataStore())

    @Test
    fun `leadTime defaults to OFF and persists updates`() = runTest(UnconfinedTestDispatcher()) {
        val prefs = createPrefs()
        assertEquals(ReminderLeadTime.OFF, prefs.getLeadTime())
        assertEquals(ReminderLeadTime.OFF, prefs.leadTime.first())

        prefs.setLeadTime(ReminderLeadTime.MIN_10)
        assertEquals(ReminderLeadTime.MIN_10, prefs.getLeadTime())
        assertEquals(ReminderLeadTime.MIN_10, prefs.leadTime.first())

        prefs.setLeadTime(ReminderLeadTime.OFF)
        assertEquals(ReminderLeadTime.OFF, prefs.getLeadTime())
    }

    @Test
    fun `markDeliveredAndPrune keeps future keys and removes expired keys`() =
        runTest(UnconfinedTestDispatcher()) {
            val prefs = createPrefs()
            val nowMillis = 10_000L
            val expired = "1|20261228|600|OUTAGE@9000"
            val future = "1|20261228|720|OUTAGE@12000"

            prefs.markDeliveredAndPrune(setOf(expired, future), nowMillis)
            assertEquals(setOf(future), prefs.getDeliveredKeys())

            prefs.pruneDeliveredKeys(13_000L)
            assertEquals(emptySet<String>(), prefs.getDeliveredKeys())
        }
}

private class FakePreferencesDataStore : DataStore<Preferences> {
    private val mutex = Mutex()
    private val state = MutableStateFlow(emptyPreferences())

    override val data: Flow<Preferences> = state.asStateFlow()

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock {
            val updated = transform(state.value)
            state.value = updated
            updated
        }
}
