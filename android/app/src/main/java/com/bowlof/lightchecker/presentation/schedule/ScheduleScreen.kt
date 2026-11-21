package com.bowlof.lightchecker.presentation.schedule

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.domain.model.SelectedScheduleDay
import com.bowlof.lightchecker.domain.time.KyivTime
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleRoute(
    onOpenSettings: () -> Unit,
    availableUpdateVersion: String? = null,
    onOpenAvailableUpdate: () -> Unit = {},
    viewModel: ScheduleViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { snackbarHostState.showSnackbar(it) }
    }

    var tick by remember { mutableIntStateOf(0) }
    val kyivNow = remember(tick) { KyivTime.zonedNow() }
    val currentKyivDate = kyivNow.toLocalDate()

    LifecycleResumeEffect(Unit) {
        tick++
        viewModel.onScreenResumed()
        onPauseOrDispose { }
    }

    LaunchedEffect(currentKyivDate) {
        viewModel.onScreenResumed()
    }

    LaunchedEffect(tick) {
        val delayMs = ((60 - kyivNow.second) * 1000L - kyivNow.nano / 1_000_000L)
            .coerceAtLeast(1_000L)
        delay(delayMs)
        tick++
    }
    val nowMinute = kyivNow.hour * 60 + kyivNow.minute

    val settingsCd = stringResource(R.string.nav_settings_content_desc)
    val selectedPlace = if (ui.places.isNotEmpty()) {
        ui.places[ui.selectedTabIndex.coerceIn(0, ui.places.lastIndex)]
    } else {
        null
    }

    PullToRefreshBox(
        isRefreshing = ui.isRefreshing,
        onRefresh = { viewModel.refresh() },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.schedule_title)) },
                    actions = {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.semantics {
                                contentDescription = settingsCd
                            },
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null)
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                val context = LocalContext.current
                FloatingActionButton(
                    onClick = { requestPinWidget(context, selectedPlace) },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_widgets),
                        contentDescription = stringResource(R.string.schedule_add_widget),
                    )
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (ui.places.size > 1 && selectedPlace != null) {
                    PlaceSelectorRow(
                        places = ui.places,
                        selectedPlace = selectedPlace,
                        onSelectTab = viewModel::selectTab,
                    )
                }

                DaySelectorRow(
                    selectedDay = ui.selectedDay,
                    onSelectDay = viewModel::selectDay,
                )

                if (availableUpdateVersion != null) {
                    FilledTonalButton(
                        onClick = onOpenAvailableUpdate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_system_update),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(
                                R.string.schedule_update_available_banner,
                                availableUpdateVersion,
                            ),
                        )
                    }
                }

                ui.lastSyncFormatted?.let { syncTime ->
                    Text(
                        stringResource(R.string.schedule_last_sync, syncTime),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                if (ui.selectedDay == SelectedScheduleDay.Today && ui.intervals.isNotEmpty()) {
                    CountdownBanner(
                        intervals = ui.intervals,
                        nowMinute = nowMinute,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                ScheduleDayContent(
                    ui = ui,
                    nowMinute = nowMinute,
                    onOpenSettings = onOpenSettings,
                )
            }
        }
    }
}
