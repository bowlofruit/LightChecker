@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.bowlof.lightchecker.presentation.schedule

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.bowlof.lightchecker.domain.model.DaySchedule
import com.bowlof.lightchecker.domain.model.LocationSource
import com.bowlof.lightchecker.domain.model.OutageInterval
import com.bowlof.lightchecker.domain.model.SavedPlace
import com.bowlof.lightchecker.domain.model.SelectedScheduleDay
import com.bowlof.lightchecker.domain.repository.LocationsRepository
import com.bowlof.lightchecker.domain.repository.ScheduleRepository
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.domain.usecase.GetDayScheduleForPlaceUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScheduleViewModelTest {

    private class MutableClock(var currentInstant: Instant) : Clock() {
        override fun getZone(): ZoneId = KyivTime.zone
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = currentInstant
    }

    private val mainDispatcher = StandardTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scheduleRepo = mockk<ScheduleRepository>()
    private val locationsRepo = mockk<LocationsRepository>()
    private val initialInstant = ZonedDateTime.of(2026, 6, 15, 23, 55, 0, 0, KyivTime.zone).toInstant()
    private val clock = MutableClock(initialInstant)
    private val useCase = GetDayScheduleForPlaceUseCase(scheduleRepo, clock)

    private val place = SavedPlace(
        id = 1L,
        regionId = "reg",
        queueId = "q",
        cityId = "kyiv",
        cityDisplayName = "Київ",
        queueDisplayName = "2.1",
        sortOrder = 0,
        isWidgetPrimary = true,
        latitude = null,
        longitude = null,
        locationSource = LocationSource.USER_MANUAL,
    )

    private val secondPlace = SavedPlace(
        id = 2L,
        regionId = "lviv",
        queueId = "1.2",
        cityId = "lviv",
        cityDisplayName = "Львів",
        queueDisplayName = "1.2",
        sortOrder = 1,
        isWidgetPrimary = true,
        latitude = null,
        longitude = null,
        locationSource = LocationSource.USER_MANUAL,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        every { locationsRepo.observeSavedPlaces() } returns flowOf(listOf(place))
        val today = KyivTime.todayYyyymmdd(clock)
        every { scheduleRepo.observeDaySchedule(any(), any(), today) } returns flowOf(
            DaySchedule(
                effectiveDateYyyymmdd = today,
                cachedVersion = 1L,
                intervals = listOf(OutageInterval(60, 120)),
            ),
        )
        coEvery { scheduleRepo.refreshSchedules(any()) } returns false
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `uiState exposes formatted intervals for today`() = runTest(mainDispatcher) {
        val vm = ScheduleViewModel(context, locationsRepo, scheduleRepo, useCase, clock)
        backgroundScope.launch(mainDispatcher) { vm.uiState.collect { } }
        advanceUntilIdle()
        assertTrue(vm.uiState.value.intervalLines.isNotEmpty())
    }

    @Test
    fun `initial tab defaults to widget primary place`() = runTest(mainDispatcher) {
        val nonPrimaryFirst = place.copy(isWidgetPrimary = false)
        every { locationsRepo.observeSavedPlaces() } returns flowOf(listOf(nonPrimaryFirst, secondPlace))
        val vm = ScheduleViewModel(context, locationsRepo, scheduleRepo, useCase, clock)
        backgroundScope.launch(mainDispatcher) { vm.uiState.collect { } }
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.selectedTabIndex)
    }

    @Test
    fun `selectPlaceByRegionQueue resolves pending deep link after places emit`() = runTest(mainDispatcher) {
        val placesFlow = MutableStateFlow<List<SavedPlace>>(emptyList())
        every { locationsRepo.observeSavedPlaces() } returns placesFlow
        val vm = ScheduleViewModel(context, locationsRepo, scheduleRepo, useCase, clock)
        backgroundScope.launch(mainDispatcher) { vm.uiState.collect { } }
        advanceUntilIdle()

        vm.selectPlaceByRegionQueue("lviv", "1.2")
        placesFlow.value = listOf(place, secondPlace)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.selectedTabIndex)
    }

    @Test
    fun `refresh failure emits snackbar message`() = runTest(mainDispatcher) {
        coEvery { scheduleRepo.refreshSchedule(any(), any()) } throws IOException("net")
        val vm = ScheduleViewModel(context, locationsRepo, scheduleRepo, useCase, clock)
        backgroundScope.launch(mainDispatcher) { vm.uiState.collect { } }
        advanceUntilIdle()
        vm.snackbarMessages.test {
            vm.refresh()
            advanceUntilIdle()
            assertTrue(awaitItem().isNotBlank())
        }
    }

    @Test
    fun `onScreenResumed after midnight switches observed day and refreshes`() = runTest(mainDispatcher) {
        val vm = ScheduleViewModel(context, locationsRepo, scheduleRepo, useCase, clock)
        backgroundScope.launch(mainDispatcher) { vm.uiState.collect { } }
        advanceUntilIdle()

        clock.currentInstant = ZonedDateTime.of(2026, 6, 16, 0, 1, 0, 0, KyivTime.zone).toInstant()
        val nextDay = KyivTime.todayYyyymmdd(clock)
        every { scheduleRepo.observeDaySchedule(any(), any(), nextDay) } returns flowOf(
            DaySchedule(
                effectiveDateYyyymmdd = nextDay,
                cachedVersion = 2L,
                intervals = listOf(OutageInterval(180, 300)),
            ),
        )

        vm.onScreenResumed()
        advanceUntilIdle()

        assertEquals(listOf("03:00–05:00"), vm.uiState.value.intervalLines)
        coVerify(exactly = 2) { scheduleRepo.refreshSchedules(any()) }
    }

    @Test
    fun `hasDataForSelectedDay is true when cachedVersion exists with zero intervals`() = runTest(mainDispatcher) {
        val today = KyivTime.todayYyyymmdd(clock)
        every { scheduleRepo.observeDaySchedule(any(), any(), today) } returns flowOf(
            DaySchedule(
                effectiveDateYyyymmdd = today,
                cachedVersion = 1L,
                intervals = emptyList(),
            ),
        )
        val vm = ScheduleViewModel(context, locationsRepo, scheduleRepo, useCase, clock)
        backgroundScope.launch(mainDispatcher) { vm.uiState.collect { } }
        advanceUntilIdle()
        assertTrue(vm.uiState.value.hasDataForSelectedDay)
        assertTrue(vm.uiState.value.intervalLines.isEmpty())
    }

    @Test
    fun `selectDay Tomorrow triggers refresh when auto refresh is stale`() = runTest(mainDispatcher) {
        val tomorrow = KyivTime.tomorrowYyyymmdd(clock)
        every { scheduleRepo.observeDaySchedule(any(), any(), tomorrow) } returns flowOf(
            DaySchedule(
                effectiveDateYyyymmdd = tomorrow,
                cachedVersion = 1L,
                intervals = emptyList(),
            ),
        )
        val vm = ScheduleViewModel(context, locationsRepo, scheduleRepo, useCase, clock)
        backgroundScope.launch(mainDispatcher) { vm.uiState.collect { } }
        advanceUntilIdle()

        clock.currentInstant = clock.currentInstant.plusSeconds(6 * 60L)
        vm.selectDay(SelectedScheduleDay.Tomorrow)
        advanceUntilIdle()

        coVerify(exactly = 2) { scheduleRepo.refreshSchedules(any()) }
    }
}
