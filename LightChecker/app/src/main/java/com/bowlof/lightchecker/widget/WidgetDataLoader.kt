package com.bowlof.lightchecker.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.bowlof.lightchecker.BuildConfig
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.data.local.db.OutageSlotEntity
import com.bowlof.lightchecker.data.local.db.SavedLocationEntity
import com.bowlof.lightchecker.data.theme.ThemePreferences
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.OutageInterval
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.presentation.util.DemoSchedulePreview
import com.bowlof.lightchecker.presentation.util.OutageIntervalFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.ZonedDateTime
import kotlin.time.Duration.Companion.milliseconds

internal enum class SlotState {
    ACTIVE,
    UPCOMING,
    PAST,
}

internal data class WidgetSlotItem(
    val label: String,
    val state: SlotState,
)

internal data class WidgetData(
    val cityTitle: String,
    val queueShort: String?,
    val queueFull: String?,
    val dayLabelFull: String,
    val dayLabelShort: String,
    val slots: List<WidgetSlotItem>,
    val emptyMessage: String? = null,
    val regionId: String? = null,
    val queueId: String? = null,
    val theme: AppThemeConfig = AppThemeConfig(),
)

internal class WidgetDataLoader(
    private val context: Context,
    private val db: LightCheckerDatabase,
    private val prefsDataStore: DataStore<Preferences>,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(
        boundRegion: String?,
        boundQueue: String?,
        showTomorrow: Boolean,
    ): Flow<WidgetData> {
        val targetDay = if (showTomorrow) KyivTime.tomorrowYyyymmdd() else KyivTime.todayYyyymmdd()
        val dayLabelFull = context.getString(
            if (showTomorrow) R.string.schedule_tomorrow else R.string.schedule_today,
        )
        val dayLabelShort = context.getString(
            if (showTomorrow) R.string.widget_tomorrow_short else R.string.widget_today_short,
        )
        val locationFlow = db.savedLocationDao().observeAll().map { all ->
            resolveTargetPlace(all, boundRegion, boundQueue)
        }
        val demoFlow = if (BuildConfig.DEBUG) {
            prefsDataStore.data.map { it[DemoSchedulePreview.uiDemoScheduleKey] == true }
        } else {
            flowOf(false)
        }
        val themeFlow = prefsDataStore.data.map { ThemePreferences.fromPreferences(it) }

        return combine(locationFlow, demoFlow, themeFlow) { place, demo, theme ->
            Triple(place, demo, theme)
        }.flatMapLatest { (place, demoSchedule, themeConfig) ->
            if (place == null) {
                flowOf(
                    WidgetData(
                        cityTitle = context.getString(R.string.widget_no_place),
                        queueShort = null,
                        queueFull = null,
                        dayLabelFull = dayLabelFull,
                        dayLabelShort = dayLabelShort,
                        slots = emptyList(),
                        theme = themeConfig,
                    ),
                )
            } else {
                db.outageSlotDao()
                    .observeSlots(place.regionId, place.queueId, targetDay)
                    .flatMapLatest { slots ->
                        slotBoundaryTickerFlow(slots, demoSchedule, showTomorrow).map {
                            buildWidgetData(
                                place = place,
                                dayLabelFull = dayLabelFull,
                                dayLabelShort = dayLabelShort,
                                showTomorrow = showTomorrow,
                                slots = slots,
                                demoSchedule = demoSchedule,
                                themeConfig = themeConfig,
                            )
                        }
                    }
            }
        }
    }

    private fun slotBoundaryTickerFlow(
        slots: List<OutageSlotEntity>,
        demoSchedule: Boolean,
        showTomorrow: Boolean,
    ): Flow<Unit> = flow {
        emit(Unit)
        if (showTomorrow || demoSchedule) return@flow
        while (true) {
            delay(millisUntilNextSlotBoundary(slots).milliseconds)
            emit(Unit)
        }
    }

    private fun millisUntilNextSlotBoundary(slots: List<OutageSlotEntity>): Long {
        val now = ZonedDateTime.now(KyivTime.zone)
        val nowMinute = now.hour * 60 + now.minute
        val nextMinute = slots
            .flatMap { listOf(it.startMinute, it.endMinute) }
            .filter { it > nowMinute && it < MINUTES_PER_DAY }
            .minOrNull()
            ?: MINUTES_PER_DAY
        val targetTime = now.toLocalDate()
            .atStartOfDay(KyivTime.zone)
            .plusMinutes(nextMinute.toLong())
            .plusSeconds(1)
        return (targetTime.toInstant().toEpochMilli() - now.toInstant().toEpochMilli())
            .coerceAtLeast(1_000L)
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

    @Suppress("LongParameterList")
    private fun buildWidgetData(
        place: SavedLocationEntity,
        dayLabelFull: String,
        dayLabelShort: String,
        showTomorrow: Boolean,
        slots: List<OutageSlotEntity>,
        demoSchedule: Boolean,
        themeConfig: AppThemeConfig,
    ): WidgetData {
        val now = ZonedDateTime.now(KyivTime.zone)
        val nowMinute = now.hour * 60 + now.minute

        val items = if (demoSchedule) {
            DemoSchedulePreview.intervals.map { interval ->
                WidgetSlotItem(
                    label = OutageIntervalFormatter.format(interval),
                    state = slotStateFor(interval.startMinute, interval.endMinute, nowMinute, showTomorrow),
                )
            }
        } else {
            slots.map { slot ->
                val interval = OutageInterval(slot.startMinute, slot.endMinute)
                WidgetSlotItem(
                    label = OutageIntervalFormatter.format(interval),
                    state = slotStateFor(slot.startMinute, slot.endMinute, nowMinute, showTomorrow),
                )
            }
        }

        val emptyMessage = if (items.isEmpty()) {
            context.getString(R.string.widget_empty_day)
        } else {
            null
        }
        return WidgetData(
            cityTitle = place.cityDisplayName,
            queueShort = place.queueId,
            queueFull = place.queueDisplayName,
            dayLabelFull = dayLabelFull,
            dayLabelShort = dayLabelShort,
            slots = items,
            emptyMessage = emptyMessage,
            regionId = place.regionId,
            queueId = place.queueId,
            theme = themeConfig,
        )
    }

    private fun slotStateFor(
        startMinute: Int,
        endMinute: Int,
        nowMinute: Int,
        isTomorrow: Boolean,
    ): SlotState {
        if (isTomorrow) return SlotState.UPCOMING
        return when {
            nowMinute in startMinute until endMinute -> SlotState.ACTIVE
            nowMinute >= endMinute -> SlotState.PAST
            else -> SlotState.UPCOMING
        }
    }

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
    }
}
