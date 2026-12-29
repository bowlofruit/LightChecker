package com.bowlof.lightchecker.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.data.local.db.OutageSlotEntity
import com.bowlof.lightchecker.data.local.db.SavedLocationEntity
import com.bowlof.lightchecker.data.theme.ThemePreferences
import com.bowlof.lightchecker.domain.model.AppThemeConfig
import com.bowlof.lightchecker.domain.model.OutageInterval
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.presentation.util.OutageIntervalFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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

internal data class WidgetDualData(
    val today: WidgetData,
    val tomorrow: WidgetData,
) {
    fun forDay(showTomorrow: Boolean): WidgetData = if (showTomorrow) tomorrow else today
}

internal class WidgetDataLoader(
    private val context: Context,
    private val db: LightCheckerDatabase,
    private val prefsDataStore: DataStore<Preferences>,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(
        boundRegion: String?,
        boundQueue: String?,
    ): Flow<WidgetDualData> {
        val todayLabelFull = context.getString(R.string.schedule_today)
        val todayLabelShort = context.getString(R.string.widget_today_short)
        val tomorrowLabelFull = context.getString(R.string.schedule_tomorrow)
        val tomorrowLabelShort = context.getString(R.string.widget_tomorrow_short)
        val locationFlow = db.savedLocationDao().observeAll().map { all ->
            resolveTargetPlace(all, boundRegion, boundQueue)
        }
        val themeFlow = prefsDataStore.data.map { ThemePreferences.fromPreferences(it) }
        val kyivDateFlow = KyivTime.observeLocalDate()

        return combine(locationFlow, themeFlow, kyivDateFlow) { place, theme, todayDate ->
            Triple(place, theme, todayDate)
        }.flatMapLatest { (place, themeConfig, todayDate) ->
            if (place == null) {
                val noPlaceTitle = context.getString(R.string.widget_no_place)
                flowOf(
                    WidgetDualData(
                        today = WidgetData(
                            cityTitle = noPlaceTitle,
                            queueShort = null,
                            queueFull = null,
                            dayLabelFull = todayLabelFull,
                            dayLabelShort = todayLabelShort,
                            slots = emptyList(),
                            theme = themeConfig,
                        ),
                        tomorrow = WidgetData(
                            cityTitle = noPlaceTitle,
                            queueShort = null,
                            queueFull = null,
                            dayLabelFull = tomorrowLabelFull,
                            dayLabelShort = tomorrowLabelShort,
                            slots = emptyList(),
                            theme = themeConfig,
                        ),
                    ),
                )
            } else {
                val todayDay = KyivTime.toYyyymmdd(todayDate)
                val tomorrowDay = KyivTime.toYyyymmdd(todayDate.plusDays(1))
                combine(
                    db.outageSlotDao().observeSlots(place.regionId, place.queueId, todayDay),
                    db.outageSlotDao().observeSlots(place.regionId, place.queueId, tomorrowDay),
                ) { todaySlots, tomorrowSlots ->
                    todaySlots to tomorrowSlots
                }.flatMapLatest { (todaySlots, tomorrowSlots) ->
                    slotBoundaryTickerFlow(todaySlots).map {
                        WidgetDualData(
                            today = buildWidgetData(
                                place = place,
                                dayLabelFull = todayLabelFull,
                                dayLabelShort = todayLabelShort,
                                showTomorrow = false,
                                slots = todaySlots,
                                themeConfig = themeConfig,
                            ),
                            tomorrow = buildWidgetData(
                                place = place,
                                dayLabelFull = tomorrowLabelFull,
                                dayLabelShort = tomorrowLabelShort,
                                showTomorrow = true,
                                slots = tomorrowSlots,
                                themeConfig = themeConfig,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun slotBoundaryTickerFlow(
        todaySlots: List<OutageSlotEntity>,
    ): Flow<Unit> = flow {
        emit(Unit)
        val boundaries = todaySlots.flatMap { listOf(it.startMinute, it.endMinute) }
        while (true) {
            delay(KyivTime.millisUntilNextSlotBoundary(boundaries).milliseconds)
            emit(Unit)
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
        place: SavedLocationEntity,
        dayLabelFull: String,
        dayLabelShort: String,
        showTomorrow: Boolean,
        slots: List<OutageSlotEntity>,
        themeConfig: AppThemeConfig,
    ): WidgetData {
        val nowMinute = KyivTime.currentMinuteOfDay()

        val items = slots.map { slot ->
            val interval = OutageInterval(slot.startMinute, slot.endMinute)
            WidgetSlotItem(
                label = OutageIntervalFormatter.format(interval),
                state = slotStateFor(slot.startMinute, slot.endMinute, nowMinute, showTomorrow),
            )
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
}

internal fun slotStateFor(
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
