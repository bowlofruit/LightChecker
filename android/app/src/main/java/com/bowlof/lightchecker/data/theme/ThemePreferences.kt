package com.bowlof.lightchecker.data.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.updateAll
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.ThemeMode
import com.bowlof.lightchecker.domain.model.ThemePalette
import com.bowlof.lightchecker.widget.OutageGlanceAppWidget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ThemePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
) {

    val themeConfig: Flow<AppThemeConfig> = dataStore.data
        .map { fromPreferences(it) }
        .distinctUntilChanged()

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE_KEY] = mode.name }
        runCatching { OutageGlanceAppWidget().updateAll(context) }
            .onFailure { error ->
                if (error is CancellationException) throw error
                Timber.w(error, "Failed to update widget after theme mode change")
            }
    }

    suspend fun setThemePalette(palette: ThemePalette) {
        dataStore.edit { it[THEME_PALETTE_KEY] = palette.name }
        runCatching { OutageGlanceAppWidget().updateAll(context) }
            .onFailure { error ->
                if (error is CancellationException) throw error
                Timber.w(error, "Failed to update widget after theme palette change")
            }
    }

    companion object {
        val THEME_MODE_KEY = stringPreferencesKey("app_theme_mode")
        val THEME_PALETTE_KEY = stringPreferencesKey("app_theme_palette")

        fun fromPreferences(prefs: Preferences): AppThemeConfig {
            val mode = prefs[THEME_MODE_KEY]
                ?.let { raw -> runCatching { ThemeMode.valueOf(raw) }.getOrNull() }
                ?: ThemeMode.SYSTEM
            val palette = prefs[THEME_PALETTE_KEY]
                ?.let { raw -> runCatching { ThemePalette.valueOf(raw) }.getOrNull() }
                ?: ThemePalette.AMBER
            return AppThemeConfig(mode = mode, palette = palette)
        }
    }
}
