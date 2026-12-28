@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.bowlof.lightchecker.presentation.settings

import android.content.Context
import app.cash.turbine.test
import com.bowlof.lightchecker.data.reminder.ReminderPreferences
import com.bowlof.lightchecker.data.theme.ThemePreferences
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.ReminderLeadTime
import com.bowlof.lightchecker.domain.model.SavedPlace
import com.bowlof.lightchecker.domain.model.ThemeMode
import com.bowlof.lightchecker.domain.model.ThemePalette
import com.bowlof.lightchecker.domain.repository.LocationsRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var repo: LocationsRepository
    private lateinit var themePreferences: ThemePreferences
    private lateinit var reminderPreferences: ReminderPreferences
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = mockk(relaxed = true)
        repo = mockk(relaxed = true)
        themePreferences = mockk(relaxed = true)
        reminderPreferences = mockk(relaxed = true)
        every { repo.observeSavedPlaces() } returns flowOf(listOf(testPlace()))
        every { themePreferences.themeConfig } returns flowOf(AppThemeConfig())
        every { reminderPreferences.leadTime } returns flowOf(ReminderLeadTime.OFF)
        viewModel = SettingsViewModel(
            context,
            repo,
            themePreferences,
            reminderPreferences,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `places flow emits saved places from repository`() = runTest(testDispatcher) {
        viewModel.places.test {
            assertEquals(emptyList<SavedPlace>(), awaitItem())
            assertEquals(listOf(testPlace()), awaitItem())
        }
    }

    @Test
    fun `deletePlace calls repository deletePlace`() = runTest(testDispatcher) {
        viewModel.deletePlace(1L)
        advanceUntilIdle()
        coVerify { repo.deletePlace(1L) }
    }

    @Test
    fun `toggleNotifications calls repository setNotificationsEnabled`() = runTest(testDispatcher) {
        viewModel.toggleNotifications(1L, false)
        advanceUntilIdle()
        coVerify { repo.setNotificationsEnabled(1L, false) }
    }

    @Test
    fun `swapOrder calls repository swapSortOrder`() = runTest(testDispatcher) {
        viewModel.swapOrder(1L, 2L)
        advanceUntilIdle()
        coVerify { repo.swapSortOrder(1L, 2L) }
    }

    @Test
    fun `setThemeMode delegates to ThemePreferences`() = runTest(testDispatcher) {
        viewModel.setThemeMode(ThemeMode.DARK)
        advanceUntilIdle()
        coVerify { themePreferences.setThemeMode(ThemeMode.DARK) }
    }

    @Test
    fun `setThemePalette delegates to ThemePreferences`() = runTest(testDispatcher) {
        viewModel.setThemePalette(ThemePalette.OCEAN)
        advanceUntilIdle()
        coVerify { themePreferences.setThemePalette(ThemePalette.OCEAN) }
    }

    @Test
    fun `setReminderLeadTime delegates to ReminderPreferences`() = runTest(testDispatcher) {
        viewModel.setReminderLeadTime(ReminderLeadTime.MIN_15)
        advanceUntilIdle()
        coVerify { reminderPreferences.setLeadTime(ReminderLeadTime.MIN_15) }
    }

    private fun testPlace(id: Long = 1) = SavedPlace(
        id = id,
        regionId = "r",
        queueId = "q",
        cityId = "c",
        cityDisplayName = "City",
        queueDisplayName = "Queue 1",
        sortOrder = 0,
        isWidgetPrimary = false,
        latitude = null,
        longitude = null,
        locationSource = null,
    )
}
