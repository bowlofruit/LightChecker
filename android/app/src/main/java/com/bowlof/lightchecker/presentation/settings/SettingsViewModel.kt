package com.bowlof.lightchecker.presentation.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bowlof.lightchecker.data.reminder.ReminderPreferences
import com.bowlof.lightchecker.data.theme.ThemePreferences
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.ReminderLeadTime
import com.bowlof.lightchecker.domain.model.ThemeMode
import com.bowlof.lightchecker.domain.model.ThemePalette
import com.bowlof.lightchecker.domain.repository.LocationsRepository
import com.bowlof.lightchecker.reminder.OutageReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val locationsRepository: LocationsRepository,
    private val themePreferences: ThemePreferences,
    private val reminderPreferences: ReminderPreferences,
) : ViewModel() {

    val places = locationsRepository.observeSavedPlaces()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val themeConfig = themePreferences.themeConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppThemeConfig())

    val reminderLeadTime = reminderPreferences.leadTime
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReminderLeadTime.OFF)

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { themePreferences.setThemeMode(mode) }
    }

    fun setThemePalette(palette: ThemePalette) {
        viewModelScope.launch { themePreferences.setThemePalette(palette) }
    }

    fun setReminderLeadTime(leadTime: ReminderLeadTime) {
        viewModelScope.launch {
            reminderPreferences.setLeadTime(leadTime)
            runCatching { OutageReminderScheduler.reschedule(context) }
                .onFailure { Timber.w(it, "reminder reschedule after setting change") }
        }
    }

    fun deletePlace(id: Long) {
        viewModelScope.launch { locationsRepository.deletePlace(id) }
    }

    fun toggleNotifications(id: Long, enabled: Boolean) {
        viewModelScope.launch { locationsRepository.setNotificationsEnabled(id, enabled) }
    }

    fun swapOrder(idA: Long, idB: Long) {
        viewModelScope.launch { locationsRepository.swapSortOrder(idA, idB) }
    }
}
