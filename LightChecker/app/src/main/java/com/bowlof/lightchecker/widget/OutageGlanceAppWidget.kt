package com.bowlof.lightchecker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.bowlof.lightchecker.BuildConfig
import com.bowlof.lightchecker.MainActivity
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.data.local.db.OutageSlotEntity
import com.bowlof.lightchecker.data.local.db.SavedLocationEntity
import com.bowlof.lightchecker.di.GlanceWidgetEntryPoint
import com.bowlof.lightchecker.domain.model.OutageInterval
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.presentation.util.DateFormatter
import com.bowlof.lightchecker.presentation.util.DemoSchedulePreview
import com.bowlof.lightchecker.presentation.util.OutageIntervalFormatter
import com.bowlof.lightchecker.work.SyncScheduleWorker
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private val DarkBlue = Color(0xFF1E3A5F)
private val Amber = Color(0xFFF59E0B)
private val White = Color(0xFFFFFFFF)
private val DarkSurface = Color(0xFF1C1917)
private val LightText = Color(0xFFE6E1D9)
private val Slate400 = Color(0xFF94A3B8)

private val SHOW_TOMORROW_KEY = booleanPreferencesKey("show_tomorrow")
private val TOMORROW_PARAM = ActionParameters.Key<Boolean>("tomorrow")
private val DEEP_LINK_REGION_PARAM = ActionParameters.Key<String>(SyncScheduleWorker.EXTRA_REGION)
private val DEEP_LINK_QUEUE_PARAM = ActionParameters.Key<String>(SyncScheduleWorker.EXTRA_QUEUE)

class OutageGlanceAppWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = EntryPointAccessors.fromApplication(
            context.applicationContext,
            GlanceWidgetEntryPoint::class.java,
        )
        val db = entry.database()
        val prefsDataStore = entry.preferencesDataStore()

        provideContent {
            val widgetPrefs = currentState<Preferences>()
            val showTomorrow = widgetPrefs[SHOW_TOMORROW_KEY] ?: false
            val boundRegion = widgetPrefs[WIDGET_REGION_KEY]
            val boundQueue = widgetPrefs[WIDGET_QUEUE_KEY]

            val dataFlow = remember(boundRegion, boundQueue, showTomorrow) {
                observeWidgetData(
                    context = context,
                    db = db,
                    prefsDataStore = prefsDataStore,
                    boundRegion = boundRegion,
                    boundQueue = boundQueue,
                    showTomorrow = showTomorrow,
                )
            }
            val data by dataFlow.collectAsState(
                initial = WidgetData(
                    title = context.getString(R.string.app_name),
                    subtitle = null,
                    intervals = emptyList(),
                ),
            )
            WidgetContent(data = data, showTomorrow = showTomorrow)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeWidgetData(
        context: Context,
        db: LightCheckerDatabase,
        prefsDataStore: DataStore<Preferences>,
        boundRegion: String?,
        boundQueue: String?,
        showTomorrow: Boolean,
    ): Flow<WidgetData> {
        val targetDay = if (showTomorrow) KyivTime.tomorrowYyyymmdd() else KyivTime.todayYyyymmdd()
        val locationFlow = db.savedLocationDao().observeAll().map { all ->
            resolveTargetPlace(all, boundRegion, boundQueue)
        }
        val demoFlow = if (BuildConfig.DEBUG) {
            prefsDataStore.data.map { it[DemoSchedulePreview.uiDemoScheduleKey] == true }
        } else {
            flowOf(false)
        }
        return combine(locationFlow, demoFlow) { place, demo -> place to demo }
            .flatMapLatest { (place, demoSchedule) ->
                if (place == null) {
                    flowOf(
                        WidgetData(
                            title = context.getString(R.string.widget_no_place),
                            subtitle = null,
                            intervals = emptyList(),
                        ),
                    )
                } else {
                    db.outageSlotDao()
                        .observeSlots(place.regionId, place.queueId, targetDay)
                        .map { slots -> buildWidgetData(context, place, targetDay, slots, demoSchedule) }
                }
            }
    }

    private fun resolveTargetPlace(
        all: List<SavedLocationEntity>,
        boundRegion: String?,
        boundQueue: String?,
    ): SavedLocationEntity? {
        if (!boundRegion.isNullOrBlank() && !boundQueue.isNullOrBlank()) {
            all.firstOrNull { it.regionId == boundRegion && it.queueId == boundQueue }
                ?.let { return it }
        }
        return all.firstOrNull { it.isWidgetPrimary } ?: all.firstOrNull()
    }

    private fun buildWidgetData(
        context: Context,
        place: SavedLocationEntity,
        targetDay: Long,
        slots: List<OutageSlotEntity>,
        demoSchedule: Boolean,
    ): WidgetData {
        val intervalStrings = if (demoSchedule) {
            DemoSchedulePreview.intervals.map { OutageIntervalFormatter.format(it) }
        } else {
            slots.map { OutageIntervalFormatter.format(OutageInterval(it.startMinute, it.endMinute)) }
        }
        val emptyMessage = if (!demoSchedule && slots.isEmpty()) {
            context.getString(R.string.widget_empty_day)
        } else {
            null
        }
        return WidgetData(
            title = "${place.cityDisplayName} · ${place.queueDisplayName}",
            subtitle = DateFormatter.format(context, targetDay),
            intervals = intervalStrings,
            emptyMessage = emptyMessage,
            regionId = place.regionId,
            queueId = place.queueId,
        )
    }

    companion object {
        val WIDGET_REGION_KEY = stringPreferencesKey("widget_region_id")
        val WIDGET_QUEUE_KEY = stringPreferencesKey("widget_queue_id")
    }
}

private data class WidgetData(
    val title: String,
    val subtitle: String?,
    val intervals: List<String>,
    val emptyMessage: String? = null,
    val regionId: String? = null,
    val queueId: String? = null,
)

private data class WidgetLayoutSpec(
    val columns: Int,
    val containerPadding: Dp,
    val columnGap: Dp,
    val titleSize: TextUnit,
    val subtitleSize: TextUnit,
    val intervalSize: TextUnit,
    val boltSize: TextUnit,
    val arrowSize: TextUnit,
    val emptySize: TextUnit,
    val rowVerticalPadding: Dp,
)

private fun computeLayoutSpec(size: DpSize, itemCount: Int): WidgetLayoutSpec {
    val maxColsForWidth = when {
        size.width >= 420.dp -> 3
        size.width >= 230.dp -> 2
        else -> 1
    }
    val columns = if (itemCount > 0) minOf(maxColsForWidth, itemCount) else 1

    val containerPadding = when {
        size.width >= 320.dp && size.height >= 180.dp -> 16.dp
        size.width >= 230.dp || size.height >= 140.dp -> 14.dp
        else -> 10.dp
    }
    val columnGap = if (columns > 1) 8.dp else 0.dp
    val availableWidth = (
            size.width.value - containerPadding.value * 2 - columnGap.value * (columns - 1)
            ).coerceAtLeast(100f)
    val columnWidth = availableWidth / columns

    // ~7.5 dp per sp fits "⚡ 00:00–02:00" on one line without wrapping
    val maxIntervalSpByWidth = columnWidth / 7.5f
    val desiredIntervalSp = when {
        size.width >= 340.dp && size.height >= 160.dp -> 21f
        size.width >= 280.dp && size.height >= 130.dp -> 19f
        size.width >= 230.dp || size.height >= 150.dp -> 17f
        else -> 14f
    }
    val intervalSp = minOf(desiredIntervalSp, maxIntervalSpByWidth).coerceIn(12f, 22f)
    val titleSp = (size.width.value / 16.5f).coerceIn(14f, 22f)
    val subtitleSp = (intervalSp - 3f).coerceIn(12f, 16f)
    val boltSp = (intervalSp - 2f).coerceIn(11f, 18f)
    val arrowSp = (titleSp + 5f).coerceIn(20f, 30f)
    val emptySp = intervalSp.coerceIn(13f, 18f)
    val rowVerticalPadding = if (size.height >= 160.dp) 4.dp else 2.dp

    return WidgetLayoutSpec(
        columns = columns,
        containerPadding = containerPadding,
        columnGap = columnGap,
        titleSize = titleSp.sp,
        subtitleSize = subtitleSp.sp,
        intervalSize = intervalSp.sp,
        boltSize = boltSp.sp,
        arrowSize = arrowSp.sp,
        emptySize = emptySp.sp,
        rowVerticalPadding = rowVerticalPadding,
    )
}

@Composable
private fun WidgetContent(data: WidgetData, showTomorrow: Boolean) {
    val size = LocalSize.current
    val spec = remember(size, data.intervals.size) {
        computeLayoutSpec(size, data.intervals.size)
    }
    val rows = remember(data.intervals, spec.columns) {
        data.intervals.chunked(spec.columns)
    }
    val openActivityAction = if (data.regionId != null && data.queueId != null) {
        actionStartActivity<MainActivity>(
            actionParametersOf(
                DEEP_LINK_REGION_PARAM to data.regionId,
                DEEP_LINK_QUEUE_PARAM to data.queueId,
            ),
        )
    } else {
        actionStartActivity<MainActivity>()
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(DarkBlue, DarkSurface))
            .cornerRadius(16.dp)
            .padding(spec.containerPadding)
            .clickable(openActivityAction),
    ) {
        Text(
            text = data.title,
            style = TextStyle(
                color = ColorProvider(Amber, Amber),
                fontSize = spec.titleSize,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )

        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (data.subtitle != null) {
                Text(
                    text = data.subtitle,
                    style = TextStyle(color = ColorProvider(Slate400, Slate400), fontSize = spec.subtitleSize),
                )
            }
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = if (showTomorrow) " \u25C0 " else " \u25B6 ",
                modifier = GlanceModifier
                    .cornerRadius(8.dp)
                    .clickable(
                        actionRunCallback<ToggleDayAction>(
                            actionParametersOf(TOMORROW_PARAM to !showTomorrow),
                        ),
                    ),
                style = TextStyle(
                    color = ColorProvider(Amber, Amber),
                    fontSize = spec.arrowSize,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.height(4.dp))

        if (data.emptyMessage != null) {
            Text(
                text = data.emptyMessage,
                style = TextStyle(color = ColorProvider(White, LightText), fontSize = spec.emptySize),
            )
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(rows) { rowIntervals ->
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .padding(vertical = spec.rowVerticalPadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (colIdx in 0 until spec.columns) {
                            if (colIdx > 0) {
                                Spacer(modifier = GlanceModifier.width(spec.columnGap))
                            }
                            val interval = rowIntervals.getOrNull(colIdx)
                            if (interval != null) {
                                Row(
                                    modifier = GlanceModifier
                                        .defaultWeight()
                                        .clickable(openActivityAction),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(text = "\u26A1", style = TextStyle(fontSize = spec.boltSize))
                                    Text(
                                        text = " $interval",
                                        maxLines = 1,
                                        style = TextStyle(
                                            color = ColorProvider(White, LightText),
                                            fontSize = spec.intervalSize,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                }
                            } else {
                                Spacer(modifier = GlanceModifier.defaultWeight())
                            }
                        }
                    }
                }
            }
        }
    }
}

class ToggleDayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val tomorrow = parameters[TOMORROW_PARAM] ?: false
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[SHOW_TOMORROW_KEY] = tomorrow
        }
        OutageGlanceAppWidget().update(context, glanceId)
    }
}