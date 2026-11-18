package com.bowlof.lightchecker.presentation.schedule

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.domain.model.OutageInterval
import com.bowlof.lightchecker.domain.model.SavedPlace
import com.bowlof.lightchecker.domain.model.SelectedScheduleDay
import com.bowlof.lightchecker.domain.usecase.NextOutageCalculator
import com.bowlof.lightchecker.domain.usecase.OutageStatus
import com.bowlof.lightchecker.presentation.util.EmptyStateBox
import com.bowlof.lightchecker.presentation.util.OutageIntervalFormatter
import com.bowlof.lightchecker.widget.OutageWidgetReceiver

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaceSelectorRow(
    places: List<SavedPlace>,
    selectedPlace: SavedPlace,
    onSelectTab: (Int) -> Unit,
    onSetWidgetPrimary: (Long) -> Unit,
) {
    var placeDropdownExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExposedDropdownMenuBox(
            expanded = placeDropdownExpanded,
            onExpandedChange = { placeDropdownExpanded = it },
            modifier = Modifier.weight(1f),
        ) {
            OutlinedTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                readOnly = true,
                value = "${selectedPlace.cityDisplayName} · ${selectedPlace.queueDisplayName}",
                onValueChange = {},
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = placeDropdownExpanded) },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                singleLine = true,
            )
            ExposedDropdownMenu(
                expanded = placeDropdownExpanded,
                onDismissRequest = { placeDropdownExpanded = false },
            ) {
                places.forEachIndexed { index, place ->
                    DropdownMenuItem(
                        text = { Text("${place.cityDisplayName} · ${place.queueDisplayName}") },
                        onClick = {
                            onSelectTab(index)
                            placeDropdownExpanded = false
                        },
                    )
                }
            }
        }
        IconButton(
            onClick = { onSetWidgetPrimary(selectedPlace.id) },
            enabled = !selectedPlace.isWidgetPrimary,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_widgets),
                contentDescription = stringResource(R.string.schedule_set_widget),
                tint = if (selectedPlace.isWidgetPrimary) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
internal fun DaySelectorRow(
    selectedDay: SelectedScheduleDay,
    onSelectDay: (SelectedScheduleDay) -> Unit,
) {
    val dayOptions = listOf(
        SelectedScheduleDay.Today to stringResource(R.string.schedule_today),
        SelectedScheduleDay.Tomorrow to stringResource(R.string.schedule_tomorrow),
    )
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        for (index in dayOptions.indices) {
            val (day, label) = dayOptions[index]
            val dayCd = stringResource(R.string.schedule_day_segment_cd, label)
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = index, count = dayOptions.size),
                onClick = { onSelectDay(day) },
                selected = selectedDay == day,
                modifier = Modifier.semantics {
                    contentDescription = dayCd
                },
            ) {
                Text(label)
            }
        }
    }
}

@Composable
internal fun ScheduleDayContent(
    ui: ScheduleUiState,
    nowMinute: Int,
    onOpenSettings: () -> Unit,
) {
    when {
        ui.places.isEmpty() -> {
            EmptyStateBox(
                icon = ImageVector.vectorResource(R.drawable.ic_add_location_alt),
                message = stringResource(R.string.onboarding_pick_city_queue),
                actionLabel = stringResource(R.string.settings_add_place),
                onAction = onOpenSettings,
                modifier = Modifier.padding(32.dp),
            )
        }

        !ui.hasDataForSelectedDay && ui.intervals.isEmpty() -> {
            EmptyStateBox(
                icon = ImageVector.vectorResource(R.drawable.ic_event_busy),
                message = stringResource(R.string.schedule_empty_day),
                modifier = Modifier.padding(32.dp),
            )
        }

        ui.intervals.isNotEmpty() -> {
            val isToday = ui.selectedDay == SelectedScheduleDay.Today
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    items = ui.intervals,
                    key = { "${it.startMinute}_${it.endMinute}" },
                ) { interval ->
                    val isActive = isToday && nowMinute in interval.startMinute until interval.endMinute
                    val isPast = isToday && nowMinute >= interval.endMinute
                    val textColor = when {
                        isActive -> MaterialTheme.colorScheme.error
                        isPast -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val fontWeight = when {
                        isActive -> FontWeight.SemiBold
                        isPast -> FontWeight.Normal
                        else -> FontWeight.Medium
                    }
                    ListItem(
                        headlineContent = {
                            Text(
                                text = OutageIntervalFormatter.format(interval),
                                color = textColor,
                                fontWeight = fontWeight,
                            )
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }

        else -> {
            EmptyStateBox(
                icon = ImageVector.vectorResource(R.drawable.ic_light_mode),
                message = stringResource(R.string.schedule_no_outages),
                modifier = Modifier.padding(32.dp),
            )
        }
    }
}

@Composable
internal fun CountdownBanner(
    intervals: List<OutageInterval>,
    nowMinute: Int,
    modifier: Modifier = Modifier,
) {
    val status = remember(intervals, nowMinute) {
        NextOutageCalculator.calculate(intervals, nowMinute)
    }

    val text = when (status) {
        is OutageStatus.CurrentlyOff -> stringResource(
            R.string.schedule_currently_off,
            NextOutageCalculator.formatMinute(status.endsAtMinute),
        )
        is OutageStatus.NextOff -> {
            val h = status.minutesUntil / 60
            val m = status.minutesUntil % 60
            if (h > 0) {
                stringResource(R.string.schedule_next_off_hours, h, m)
            } else {
                stringResource(R.string.schedule_next_off_minutes, m)
            }
        }
        is OutageStatus.AllDone -> stringResource(R.string.schedule_all_done)
        is OutageStatus.NoData -> return
    }

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = when (status) {
                is OutageStatus.CurrentlyOff -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            },
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(16.dp),
            color = when (status) {
                is OutageStatus.CurrentlyOff -> MaterialTheme.colorScheme.onErrorContainer
                else -> MaterialTheme.colorScheme.onPrimaryContainer
            },
        )
    }
}

/** Ask the launcher to pin a widget pre-bound to [selectedPlace]. */
internal fun requestPinWidget(context: Context, selectedPlace: SavedPlace?) {
    val appWidgetManager = AppWidgetManager.getInstance(context)
    val provider = ComponentName(context, OutageWidgetReceiver::class.java)
    if (!appWidgetManager.isRequestPinAppWidgetSupported) return

    val callbackIntent = if (selectedPlace != null) {
        val intent = Intent(context, OutageWidgetReceiver::class.java).apply {
            action = OutageWidgetReceiver.ACTION_WIDGET_PINNED
            putExtra(OutageWidgetReceiver.EXTRA_REGION_ID, selectedPlace.regionId)
            putExtra(OutageWidgetReceiver.EXTRA_QUEUE_ID, selectedPlace.queueId)
        }
        val requestCode = (selectedPlace.regionId + selectedPlace.queueId).hashCode()
        PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    } else {
        null
    }

    appWidgetManager.requestPinAppWidget(provider, null, callbackIntent)
}
