package com.bowlof.lightchecker.presentation.schedule

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bowlof.lightchecker.BuildConfig
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.domain.model.SelectedScheduleDay
import com.bowlof.lightchecker.domain.time.KyivTime
import kotlinx.coroutines.delay
import java.time.ZonedDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleRoute(
    onOpenSettings: () -> Unit,
    viewModel: ScheduleViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { snackbarHostState.showSnackbar(it) }
    }

    var tick by remember { mutableIntStateOf(0) }
    val kyivNow = remember(tick) { ZonedDateTime.now(KyivTime.zone) }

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
                        onSetWidgetPrimary = viewModel::setWidgetPrimary,
                    )
                }

                DaySelectorRow(
                    selectedDay = ui.selectedDay,
                    onSelectDay = viewModel::selectDay,
                )

                if (BuildConfig.DEBUG && ui.places.isNotEmpty()) {
                    TextButton(
                        onClick = { viewModel.setDemoUiDataEnabled(!ui.isDemoUiData) },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        Text(
                            stringResource(
                                if (ui.isDemoUiData) {
                                    R.string.schedule_hide_demo_data
                                } else {
                                    R.string.schedule_show_demo_data
                                },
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
