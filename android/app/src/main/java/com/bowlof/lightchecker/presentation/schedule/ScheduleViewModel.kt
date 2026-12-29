@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.bowlof.lightchecker.presentation.schedule

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bowlof.lightchecker.domain.model.OutageInterval
import com.bowlof.lightchecker.domain.model.SavedPlace
import com.bowlof.lightchecker.domain.model.SelectedScheduleDay
import com.bowlof.lightchecker.domain.repository.LocationsRepository
import com.bowlof.lightchecker.domain.repository.ScheduleRepository
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.domain.usecase.GetDayScheduleForPlaceUseCase
import com.bowlof.lightchecker.presentation.util.OutageIntervalFormatter
import com.bowlof.lightchecker.presentation.util.toScheduleUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class ScheduleUiState(
    val places: List<SavedPlace> = emptyList(),
    val selectedTabIndex: Int = 0,
    val selectedDay: SelectedScheduleDay = SelectedScheduleDay.Today,
    val intervalLines: List<String> = emptyList(),
    val isRefreshing: Boolean = false,
    val hasDataForSelectedDay: Boolean = false,
    val lastSyncFormatted: String? = null,
    val intervals: List<OutageInterval> = emptyList(),
)

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val locationsRepository: LocationsRepository,
    private val scheduleRepository: ScheduleRepository,
    private val getDayScheduleForPlaceUseCase: GetDayScheduleForPlaceUseCase,
    private val clock: Clock,
) : ViewModel() {

    private val _selectedTabIndex = MutableStateFlow(0)
    private val _selectedDay = MutableStateFlow(SelectedScheduleDay.Today)
    private val _isRefreshing = MutableStateFlow(false)
    private val _currentKyivDate = MutableStateFlow(KyivTime.localDateNow(clock))

    private var pendingDeepLink: Pair<String, String>? = null
    private var initialSelectionApplied = false
    private var knownPlacesInitialized = false
    private var knownPlaceKeys: Set<Pair<String, String>> = emptySet()
    private var lastAutoRefreshDate: LocalDate? = null
    private var lastAutoRefreshMillis: Long = 0L

    init {
        refreshInBackgroundIfNeeded(force = true)
    }

    private val snackbarChannel = Channel<String>(Channel.BUFFERED)
    val snackbarMessages = snackbarChannel.receiveAsFlow()

    private val placesFlow = locationsRepository.observeSavedPlaces()
        .onEach(::handlePlacesUpdated)

    private fun handlePlacesUpdated(places: List<SavedPlace>) {
        if (places.isEmpty()) {
            knownPlaceKeys = emptySet()
            return
        }
        val currentKeys = places.map { it.regionId to it.queueId }.toSet()
        if (!knownPlacesInitialized) {
            knownPlaceKeys = currentKeys
            knownPlacesInitialized = true
        } else {
            val newlyAdded = places.firstOrNull { (it.regionId to it.queueId) !in knownPlaceKeys }
            knownPlaceKeys = currentKeys
            if (newlyAdded != null) {
                val newIdx = places.indexOfFirst { it.id == newlyAdded.id }
                if (newIdx >= 0) _selectedTabIndex.value = newIdx
                viewModelScope.launch {
                    runCatching {
                        scheduleRepository.refreshSchedule(newlyAdded.regionId, newlyAdded.queueId)
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                        Timber.w(error, "Failed to refresh schedule for newly added place")
                    }
                }
            }
        }

        val pending = pendingDeepLink
        if (pending != null) {
            val idx = places.indexOfFirst {
                it.regionId == pending.first && it.queueId == pending.second
            }
            if (idx >= 0) {
                _selectedTabIndex.value = idx
                initialSelectionApplied = true
                pendingDeepLink = null
            }
        } else if (!initialSelectionApplied) {
            val primaryIdx = places.indexOfFirst { it.isWidgetPrimary }
            if (primaryIdx >= 0) {
                _selectedTabIndex.value = primaryIdx
            }
            initialSelectionApplied = true
        }
    }

    val uiState = combine(
        placesFlow,
        _selectedTabIndex,
        _selectedDay,
        _isRefreshing,
        _currentKyivDate,
    ) { p, tab, day, refreshing, kyivDate ->
        ScheduleCombineInputs(p, tab, day, refreshing, kyivDate)
    }.flatMapLatest { inputs ->
        val (p, tab, day, refreshing, kyivDate) = inputs
        if (p.isEmpty()) {
            flowOf(
                ScheduleUiState(
                    places = p,
                    selectedTabIndex = tab,
                    selectedDay = day,
                    intervalLines = emptyList(),
                    isRefreshing = refreshing,
                    hasDataForSelectedDay = false,
                ),
            )
        } else {
            val safeTab = tab.coerceIn(0, p.lastIndex)
            val place = p[safeTab]
            getDayScheduleForPlaceUseCase.observe(place.regionId, place.queueId, day, kyivDate)
                .map { schedule ->
                    ScheduleUiState(
                        places = p,
                        selectedTabIndex = safeTab,
                        selectedDay = day,
                        intervalLines = schedule.intervals.map { OutageIntervalFormatter.format(it) },
                        isRefreshing = refreshing,
                        hasDataForSelectedDay = schedule.cachedVersion != null || schedule.intervals.isNotEmpty(),
                        lastSyncFormatted = schedule.lastSyncAtEpochMillis?.let { formatSyncTime(it) },
                        intervals = schedule.intervals,
                    )
                }
        }
    }.distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            ScheduleUiState(),
        )

    private fun formatSyncTime(epochMillis: Long): String {
        val instant = Instant.ofEpochMilli(epochMillis)
        return SYNC_TIME_FMT.format(instant.atZone(KyivTime.zone))
    }

    private data class ScheduleCombineInputs(
        val places: List<SavedPlace>,
        val tab: Int,
        val day: SelectedScheduleDay,
        val refreshing: Boolean,
        val kyivDate: LocalDate,
    )

    fun onScreenResumed() {
        val today = KyivTime.localDateNow(clock)
        val dateChanged = _currentKyivDate.value != today
        if (dateChanged) {
            _currentKyivDate.value = today
        }
        refreshInBackgroundIfNeeded(force = dateChanged)
    }

    private fun refreshInBackgroundIfNeeded(force: Boolean) {
        val today = KyivTime.localDateNow(clock)
        val nowMillis = clock.millis()
        val isFresh = lastAutoRefreshDate == today && (nowMillis - lastAutoRefreshMillis) < AUTO_REFRESH_STALE_MS
        if (!force && isFresh) return

        lastAutoRefreshDate = today
        lastAutoRefreshMillis = nowMillis
        viewModelScope.launch {
            val places = locationsRepository.observeSavedPlaces().first()
            if (places.isEmpty()) return@launch
            runCatching {
                scheduleRepository.refreshSchedules(places.map { it.regionId to it.queueId })
            }.onFailure { error ->
                if (error is CancellationException) throw error
                Timber.w(error, "Background schedule refresh failed")
            }
        }
    }

    fun selectTab(index: Int) {
        pendingDeepLink = null
        initialSelectionApplied = true
        _selectedTabIndex.update { index }
    }

    /** Auto-select the tab matching [regionId] and [queueId] (used for deep linking from notifications/widgets). */
    fun selectPlaceByRegionQueue(regionId: String, queueId: String) {
        pendingDeepLink = regionId to queueId
        val places = uiState.value.places
        val index = places.indexOfFirst { it.regionId == regionId && it.queueId == queueId }
        if (index >= 0) {
            initialSelectionApplied = true
            pendingDeepLink = null
            _selectedTabIndex.update { index }
        }
    }

    fun selectDay(day: SelectedScheduleDay) {
        _selectedDay.value = day
        if (day == SelectedScheduleDay.Tomorrow) {
            refreshInBackgroundIfNeeded(force = false)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val p = uiState.value.places
            if (p.isEmpty()) return@launch
            val tab = uiState.value.selectedTabIndex.coerceIn(0, p.lastIndex)
            val place = p[tab]
            _isRefreshing.value = true
            runCatching { scheduleRepository.refreshSchedule(place.regionId, place.queueId) }
                .onSuccess {
                    lastAutoRefreshDate = KyivTime.localDateNow(clock)
                    lastAutoRefreshMillis = clock.millis()
                }
                .onFailure { e ->
                    snackbarChannel.trySend(e.toScheduleUserMessage(appContext))
                }
            _isRefreshing.value = false
        }
    }

    companion object {
        private const val AUTO_REFRESH_STALE_MS = 5 * 60 * 1000L
        private val SYNC_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
    }
}
