package com.bowlof.lightchecker.presentation.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import java.util.Locale
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.ReminderLeadTime
import com.bowlof.lightchecker.domain.model.SavedPlace
import com.bowlof.lightchecker.domain.model.ThemeMode
import com.bowlof.lightchecker.domain.model.ThemePalette
import com.bowlof.lightchecker.ui.theme.Amber500
import com.bowlof.lightchecker.ui.theme.EmeraldPrimaryLight
import com.bowlof.lightchecker.ui.theme.LavenderPrimaryLight
import com.bowlof.lightchecker.ui.theme.OceanPrimaryLight

@Composable
internal fun DeletePlaceConfirmDialog(
    place: SavedPlace,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_delete_confirm_title)) },
        text = {
            Text(
                stringResource(
                    R.string.settings_delete_confirm_body,
                    place.cityDisplayName,
                    place.queueDisplayName,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.settings_delete_confirm_yes))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_delete_confirm_no))
            }
        },
    )
}

@Composable
internal fun ReminderSection(
    selectedLeadTime: ReminderLeadTime,
    onLeadTimeSelected: (ReminderLeadTime) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.settings_reminder_lead_time_title),
            style = MaterialTheme.typography.titleMedium,
        )

        val options = listOf(
            ReminderLeadTime.OFF to stringResource(R.string.reminder_lead_off),
            ReminderLeadTime.MIN_5 to stringResource(R.string.reminder_lead_5),
            ReminderLeadTime.MIN_10 to stringResource(R.string.reminder_lead_10),
            ReminderLeadTime.MIN_15 to stringResource(R.string.reminder_lead_15),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                val leadTime = option.first
                val label = option.second
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    selected = selectedLeadTime == leadTime,
                    onClick = { onLeadTimeSelected(leadTime) },
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun SystemRestrictionsSection(
    showExactAlarmHint: Boolean,
    showBatteryHint: Boolean,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    if (!showExactAlarmHint && !showBatteryHint) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showExactAlarmHint) {
            SystemHintRow(
                title = stringResource(R.string.settings_exact_alarm_title),
                description = stringResource(R.string.settings_exact_alarm_hint),
                actionLabel = stringResource(R.string.settings_open_system_settings),
                onAction = onOpenExactAlarmSettings,
            )
        }
        if (showBatteryHint) {
            SystemHintRow(
                title = stringResource(R.string.settings_battery_title),
                description = stringResource(batteryHintResId()),
                actionLabel = stringResource(R.string.settings_open_system_settings),
                onAction = onOpenBatterySettings,
            )
        }
    }
}

@Composable
private fun SystemHintRow(
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onAction) {
            Text(actionLabel)
        }
    }
}

private fun batteryHintResId(): Int {
    val manufacturer = Build.MANUFACTURER.lowercase(Locale.ROOT)
    return when {
        manufacturer.contains("samsung") -> R.string.settings_battery_hint_samsung
        manufacturer.contains("xiaomi") ||
            manufacturer.contains("redmi") ||
            manufacturer.contains("poco") -> R.string.settings_battery_hint_xiaomi
        else -> R.string.settings_battery_hint_generic
    }
}

@Composable
internal fun AppearanceSection(
    themeConfig: AppThemeConfig,
    onModeSelected: (ThemeMode) -> Unit,
    onPaletteSelected: (ThemePalette) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.settings_appearance),
            style = MaterialTheme.typography.titleMedium,
        )

        val modes = listOf(
            ThemeMode.SYSTEM to stringResource(R.string.theme_mode_system),
            ThemeMode.LIGHT to stringResource(R.string.theme_mode_light),
            ThemeMode.DARK to stringResource(R.string.theme_mode_dark),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, option ->
                val mode = option.first
                val label = option.second
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    selected = themeConfig.mode == mode,
                    onClick = { onModeSelected(mode) },
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        Text(
            text = stringResource(R.string.settings_theme_palette),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val palettes = buildList {
            add(PaletteOption(ThemePalette.AMBER, stringResource(R.string.theme_palette_amber), Amber500))
            add(PaletteOption(ThemePalette.OCEAN, stringResource(R.string.theme_palette_ocean), OceanPrimaryLight))
            add(PaletteOption(ThemePalette.EMERALD, stringResource(R.string.theme_palette_emerald), EmeraldPrimaryLight))
            add(PaletteOption(ThemePalette.LAVENDER, stringResource(R.string.theme_palette_lavender), LavenderPrimaryLight))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(PaletteOption(ThemePalette.DYNAMIC, stringResource(R.string.theme_palette_dynamic), null))
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(palettes, key = { it.palette.name }) { option ->
                val selected = themeConfig.palette == option.palette
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.clickable { onPaletteSelected(option.palette) },
                ) {
                    val baseModifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .then(
                            if (option.color != null) {
                                Modifier.background(option.color)
                            } else {
                                Modifier.background(
                                    Brush.linearGradient(
                                        listOf(OceanPrimaryLight, EmeraldPrimaryLight, Amber500),
                                    ),
                                )
                            },
                        )
                        .then(
                            if (selected) {
                                Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            } else {
                                Modifier
                            },
                        )

                    Box(
                        modifier = baseModifier,
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = option.label,
                                tint = if (option.palette == ThemePalette.AMBER) Color(0xFF111827) else Color.White,
                            )
                        }
                    }
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

private data class PaletteOption(
    val palette: ThemePalette,
    val label: String,
    val color: Color?,
)

@Composable
internal fun PlaceRow(
    place: SavedPlace,
    isFirst: Boolean,
    isLast: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleNotifications: () -> Unit,
    onDelete: () -> Unit,
) {
    ListItem(
        supportingContent = { Text(place.queueDisplayName) },
        leadingContent = {
            Column {
                IconButton(
                    onClick = onMoveUp,
                    enabled = !isFirst,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.settings_move_up))
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = !isLast,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.settings_move_down))
                }
            }
        },
        trailingContent = {
            Row {
                IconButton(onClick = onToggleNotifications) {
                    val cd = if (place.notificationsEnabled) {
                        stringResource(R.string.settings_notifications_on)
                    } else {
                        stringResource(R.string.settings_notifications_off)
                    }
                    if (place.notificationsEnabled) {
                        Icon(Icons.Default.Notifications, contentDescription = cd)
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_notifications_off),
                            contentDescription = cd,
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.settings_delete))
                }
            }
        },
    ) {
        Text(place.cityDisplayName)
    }
}
