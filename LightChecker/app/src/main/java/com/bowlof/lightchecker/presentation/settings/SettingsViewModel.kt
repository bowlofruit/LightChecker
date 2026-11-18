package com.bowlof.lightchecker.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bowlof.lightchecker.data.theme.ThemePreferences
import com.bowlof.lightchecker.domain.debug.DemoDataSeeder
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.ThemeMode
import com.bowlof.lightchecker.domain.model.ThemePalette
import com.bowlof.lightchecker.domain.repository.LocationsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val locationsRepository: LocationsRepository,
    private val demoDataSeeder: DemoDataSeeder,
    private val themePreferences: ThemePreferences,
) : ViewModel() {

    val places = locationsRepository.observeSavedPlaces()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val themeConfig = themePreferences.themeConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppThemeConfig())

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { themePreferences.setThemeMode(mode) }
    }

    fun setThemePalette(palette: ThemePalette) {
        viewModelScope.launch { themePreferences.setThemePalette(palette) }
    }

    fun setWidgetPrimary(id: Long) {
        viewModelScope.launch { locationsRepository.setWidgetPrimary(id) }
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

    fun seedDemoData() {
        viewModelScope.launch { demoDataSeeder.seed() }
    }
}
