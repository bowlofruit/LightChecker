package com.bowlof.lightchecker.presentation.settings

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bowlof.lightchecker.BuildConfig
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.domain.model.ReminderLeadTime
import com.bowlof.lightchecker.domain.model.SavedPlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import timber.log.Timber
import androidx.core.net.toUri

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onAddPlace: () -> Unit = {},
    onHistory: () -> Unit = {},
    onAbout: () -> Unit = {},
    onCheckUpdates: () -> Unit = {},
    isCheckingUpdates: Boolean = false,
    updateMessages: Flow<String> = emptyFlow(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val places by viewModel.places.collectAsStateWithLifecycle()
    val themeConfig by viewModel.themeConfig.collectAsStateWithLifecycle()
    val reminderLeadTime by viewModel.reminderLeadTime.collectAsStateWithLifecycle()
    var placeToDelete by remember { mutableStateOf<SavedPlace?>(null) }
    var exactAlarmsAllowed by remember { mutableStateOf(canScheduleExactAlarms(context)) }
    var batteryUnrestricted by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        exactAlarmsAllowed = canScheduleExactAlarms(context)
        batteryUnrestricted = isIgnoringBatteryOptimizations(context)
    }

    LaunchedEffect(updateMessages) {
        updateMessages.collect { snackbarHostState.showSnackbar(it) }
    }

    placeToDelete?.let { place ->
        DeletePlaceConfirmDialog(
            place = place,
            onConfirm = {
                viewModel.deletePlace(place.id)
                placeToDelete = null
            },
            onDismiss = { placeToDelete = null },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back_content_desc),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddPlace) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.settings_add_place))
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.settings_places),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            itemsIndexed(places, key = { _, p -> p.id }) { index, place ->
                PlaceRow(
                    place = place,
                    isFirst = index == 0,
                    isLast = index == places.lastIndex,
                    onMoveUp = {
                        if (index > 0) viewModel.swapOrder(place.id, places[index - 1].id)
                    },
                    onMoveDown = {
                        if (index < places.lastIndex) viewModel.swapOrder(place.id, places[index + 1].id)
                    },
                    onToggleNotifications = { viewModel.toggleNotifications(place.id, !place.notificationsEnabled) },
                    onDelete = { placeToDelete = place },
                )
            }
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                ReminderSection(
                    selectedLeadTime = reminderLeadTime,
                    onLeadTimeSelected = viewModel::setReminderLeadTime,
                )
                val showExactAlarmHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    reminderLeadTime != ReminderLeadTime.OFF &&
                    !exactAlarmsAllowed
                val showBatteryHint = !batteryUnrestricted
                SystemRestrictionsSection(
                    showExactAlarmHint = showExactAlarmHint,
                    showBatteryHint = showBatteryHint,
                    onOpenExactAlarmSettings = { openExactAlarmSettings(context) },
                    onOpenBatterySettings = { openBatteryOptimizationSettings(context) },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                AppearanceSection(
                    themeConfig = themeConfig,
                    onModeSelected = viewModel::setThemeMode,
                    onPaletteSelected = viewModel::setThemePalette,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
            }
            item {
                TextButton(onClick = onHistory) {
                    Text(stringResource(R.string.settings_history))
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onCheckUpdates,
                        enabled = !isCheckingUpdates,
                    ) {
                        Text(stringResource(R.string.settings_check_updates))
                    }
                    if (isCheckingUpdates) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
            item {
                TextButton(onClick = onAbout) {
                    Text(stringResource(R.string.settings_about))
                }
            }
            item {
                Text(
                    stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        }
    }
}

private fun canScheduleExactAlarms(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return true
    return alarmManager.canScheduleExactAlarms()
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return true
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openExactAlarmSettings(context: Context) {
    val packageUri = "package:${context.packageName}".toUri()
    val exactIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
    }
    runCatching { context.startActivity(exactIntent) }
        .onFailure { error ->
            Timber.d(error, "Exact alarm settings screen unavailable, falling back to app details")
            runCatching {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
            }.onFailure { fallbackError ->
                Timber.w(fallbackError, "Failed to open app details settings")
            }
        }
}

@SuppressLint("UseKtx")
private fun openBatteryOptimizationSettings(context: Context) {
    val packageUri = "package:${context.packageName}".toUri()
    runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
    }.onFailure { error ->
        Timber.d(error, "App details settings unavailable, falling back to battery optimization list")
        runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.onFailure { fallbackError ->
            Timber.w(fallbackError, "Failed to open battery optimization settings")
        }
    }
}
