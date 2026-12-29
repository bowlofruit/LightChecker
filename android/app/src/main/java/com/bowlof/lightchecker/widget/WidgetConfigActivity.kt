package com.bowlof.lightchecker.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bowlof.lightchecker.MainActivity
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.data.theme.ThemePreferences
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.SavedPlace
import com.bowlof.lightchecker.domain.repository.LocationsRepository
import com.bowlof.lightchecker.ui.theme.LightCheckerTheme
import com.bowlof.lightchecker.ui.theme.SyncSystemBarsEffect
import com.bowlof.lightchecker.ui.theme.isAppDarkTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class WidgetConfigActivity : ComponentActivity() {

    @Inject
    lateinit var locationsRepository: LocationsRepository

    @Inject
    lateinit var themePreferences: ThemePreferences

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        enableEdgeToEdge()
        setContent {
            val themeConfig by themePreferences.themeConfig
                .collectAsStateWithLifecycle(initialValue = AppThemeConfig())
            SyncSystemBarsEffect(darkTheme = isAppDarkTheme(themeConfig.mode))

            LightCheckerTheme(themeConfig = themeConfig) {
                val places by locationsRepository.observeSavedPlaces()
                    .collectAsStateWithLifecycle(initialValue = null)
                val scope = rememberCoroutineScope()
                var currentBound by remember { mutableStateOf<Pair<String, String>?>(null) }
                var autoBoundTriggered by remember { mutableStateOf(false) }

                LaunchedEffect(appWidgetId) {
                    runCatching {
                        val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity)
                            .getGlanceIdBy(appWidgetId)
                        val prefs = getAppWidgetState(
                            this@WidgetConfigActivity,
                            PreferencesGlanceStateDefinition,
                            glanceId,
                        )
                        val r = prefs[OutageGlanceAppWidget.WIDGET_REGION_KEY]
                        val q = prefs[OutageGlanceAppWidget.WIDGET_QUEUE_KEY]
                        if (r != null && q != null) {
                            currentBound = r to q
                        }
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                        Timber.d(error, "Failed to load current binding for widget %d", appWidgetId)
                    }
                }

                LaunchedEffect(places) {
                    val list = places ?: return@LaunchedEffect
                    if (list.size == 1 && !autoBoundTriggered) {
                        autoBoundTriggered = true
                        bindWidgetAndFinish(appWidgetId, list.first())
                    }
                }

                Scaffold(
                    topBar = {
                        TopAppBar(title = { Text(stringResource(R.string.widget_config_title)) })
                    },
                ) { padding ->
                    val currentPlaces = places
                    when {
                        currentPlaces == null -> {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(padding),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        currentPlaces.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(padding)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                            ) {
                                Text(
                                    stringResource(R.string.widget_config_empty),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Button(
                                    onClick = {
                                        startActivity(Intent(this@WidgetConfigActivity, MainActivity::class.java))
                                        finish()
                                    },
                                ) {
                                    Text(stringResource(R.string.widget_config_open_app))
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize().padding(padding),
                            ) {
                                items(currentPlaces, key = { it.id }) { place ->
                                    val isSelected = currentBound == (place.regionId to place.queueId)
                                    ListItem(
                                        supportingContent = { Text(place.queueDisplayName) },
                                        trailingContent = if (isSelected) {
                                            {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier.clickable {
                                            scope.launch {
                                                bindWidgetAndFinish(appWidgetId, place)
                                            }
                                        },
                                    ) {
                                        Text(place.cityDisplayName)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun bindWidgetAndFinish(appWidgetId: Int, place: SavedPlace) {
        val manager = GlanceAppWidgetManager(this)
        val glanceId = manager.getGlanceIdBy(appWidgetId)
        updateAppWidgetState(this, glanceId) { prefs ->
            prefs[OutageGlanceAppWidget.WIDGET_REGION_KEY] = place.regionId
            prefs[OutageGlanceAppWidget.WIDGET_QUEUE_KEY] = place.queueId
        }
        OutageGlanceAppWidget().update(this, glanceId)
        setResult(
            RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )
        finish()
    }
}
