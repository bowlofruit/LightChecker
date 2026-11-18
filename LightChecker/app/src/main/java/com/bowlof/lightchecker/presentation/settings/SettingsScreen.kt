package com.bowlof.lightchecker.presentation.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bowlof.lightchecker.BuildConfig
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.domain.model.SavedPlace

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onAddPlace: () -> Unit = {},
    onHistory: () -> Unit = {},
    onAbout: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val places by viewModel.places.collectAsStateWithLifecycle()
    val themeConfig by viewModel.themeConfig.collectAsStateWithLifecycle()
    var placeToDelete by remember { mutableStateOf<SavedPlace?>(null) }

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
                    onPrimary = { viewModel.setWidgetPrimary(place.id) },
                    onToggleNotifications = { viewModel.toggleNotifications(place.id, !place.notificationsEnabled) },
                    onDelete = { placeToDelete = place },
                )
            }
            item {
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
                TextButton(onClick = onAbout) {
                    Text(stringResource(R.string.settings_about))
                }
            }
            if (BuildConfig.DEBUG) {
                item {
                    TextButton(onClick = viewModel::seedDemoData) {
                        Text(stringResource(R.string.settings_seed_demo))
                    }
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
