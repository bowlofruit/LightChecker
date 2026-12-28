package com.bowlof.lightchecker.domain.reminder

import com.bowlof.lightchecker.domain.model.ReminderLeadTime
import com.bowlof.lightchecker.domain.time.KyivTime
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class ReminderEventType {
    OUTAGE,
    RESTORATION,
}

data class ReminderLocation(
    val id: Long,
    val regionId: String,
    val queueId: String,
    val cityDisplayName: String,
    val queueDisplayName: String,
    val notificationsEnabled: Boolean,
)

data class ReminderSlot(
    val regionId: String,
    val queueId: String,
    val effectiveDateYyyymmdd: Long,
    val startMinute: Int,
    val endMinute: Int,
)

data class ReminderEvent(
    val eventKey: String,
    val locationId: Long,
    val regionId: String,
    val queueId: String,
    val cityDisplayName: String,
    val queueDisplayName: String,
    val type: ReminderEventType,
    val eventAtMillis: Long,
    val triggerAtMillis: Long,
    val eventTimeLabel: String,
)

object OutageReminderCalculator {

    private const val MINUTES_PER_DAY = KyivTime.MINUTES_PER_DAY
    private const val KEY_SEPARATOR = "|"
    private const val DELIVERED_KEY_SEPARATOR = "@"
    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun computeEvents(
        locations: List<ReminderLocation>,
        todaySlots: List<ReminderSlot>,
        tomorrowSlots: List<ReminderSlot>,
        leadTime: ReminderLeadTime,
        deliveredKeys: Set<String> = emptySet(),
        clock: Clock = Clock.system(KyivTime.zone),
    ): List<ReminderEvent> {
        if (!leadTime.isEnabled) return emptyList()
        val activeLocations = locations.filter { it.notificationsEnabled }
        if (activeLocations.isEmpty()) return emptyList()

        val now = KyivTime.zonedNow(clock)
        val today = now.toLocalDate()
        val tomorrow = today.plusDays(1)
        val leadMillis = leadTime.minutes * 60_000L
        val deliveredEventKeys = deliveredKeys.map { it.substringBefore(DELIVERED_KEY_SEPARATOR) }.toSet()

        return activeLocations
            .flatMap { location ->
                val locToday = todaySlots.filter { it.regionId == location.regionId && it.queueId == location.queueId }
                val locTomorrow = tomorrowSlots.filter { it.regionId == location.regionId && it.queueId == location.queueId }
                computeLocationEvents(location, today, tomorrow, locToday, locTomorrow, leadMillis)
            }
            .distinctBy { it.eventKey }
            .filter { it.eventKey !in deliveredEventKeys }
            .sortedBy { it.triggerAtMillis }
    }

    fun selectFutureToSchedule(events: List<ReminderEvent>, nowMillis: Long): ReminderEvent? =
        events.filter { it.triggerAtMillis > nowMillis }.minByOrNull { it.triggerAtMillis }

    fun selectDueForDelivery(events: List<ReminderEvent>, nowMillis: Long): List<ReminderEvent> =
        events.filter { it.triggerAtMillis <= nowMillis && nowMillis < it.eventAtMillis }

    fun encodeDeliveredKey(event: ReminderEvent): String =
        "${event.eventKey}$DELIVERED_KEY_SEPARATOR${event.eventAtMillis}"

    fun pruneDeliveredKeys(deliveredKeys: Set<String>, nowMillis: Long): Set<String> =
        deliveredKeys.filterTo(mutableSetOf()) { entry ->
            val eventAt = entry.substringAfter(DELIVERED_KEY_SEPARATOR, missingDelimiterValue = "")
                .toLongOrNull()
            eventAt != null && eventAt >= nowMillis
        }

    fun notificationIdFor(eventKey: String, baseId: Int): Int =
        baseId + ((eventKey.hashCode() and 0x7fffffff) % 100_000)

    private fun computeLocationEvents(
        location: ReminderLocation,
        today: LocalDate,
        tomorrow: LocalDate,
        todaySlots: List<ReminderSlot>,
        tomorrowSlots: List<ReminderSlot>,
        leadMillis: Long,
    ): List<ReminderEvent> {
        val mergedToday = mergeAdjacentSlots(todaySlots)
        val mergedTomorrow = mergeAdjacentSlots(tomorrowSlots)
        val stitchedMidnight = mergedToday.any { it.second == MINUTES_PER_DAY } &&
            mergedTomorrow.any { it.first == 0 }

        val todayYmd = KyivTime.toYyyymmdd(today)
        val tomorrowYmd = KyivTime.toYyyymmdd(tomorrow)

        return buildList {
            for ((start, end) in mergedToday) {
                add(buildEvent(location, today, todayYmd, start, ReminderEventType.OUTAGE, leadMillis))
                if (end < MINUTES_PER_DAY) {
                    add(buildEvent(location, today, todayYmd, end, ReminderEventType.RESTORATION, leadMillis))
                } else if (!stitchedMidnight) {
                    add(buildEvent(location, tomorrow, tomorrowYmd, 0, ReminderEventType.RESTORATION, leadMillis))
                }
            }
            for ((start, end) in mergedTomorrow) {
                if (!(start == 0 && stitchedMidnight)) {
                    add(buildEvent(location, tomorrow, tomorrowYmd, start, ReminderEventType.OUTAGE, leadMillis))
                }
                if (end < MINUTES_PER_DAY) {
                    add(buildEvent(location, tomorrow, tomorrowYmd, end, ReminderEventType.RESTORATION, leadMillis))
                }
            }
        }
    }

    private fun mergeAdjacentSlots(slots: List<ReminderSlot>): List<Pair<Int, Int>> {
        val sorted = slots
            .filter { it.endMinute > it.startMinute }
            .sortedBy { it.startMinute }
        if (sorted.isEmpty()) return emptyList()

        val merged = mutableListOf<Pair<Int, Int>>()
        var currentStart = sorted[0].startMinute.coerceIn(0, MINUTES_PER_DAY)
        var currentEnd = sorted[0].endMinute.coerceIn(0, MINUTES_PER_DAY)
        for (i in 1 until sorted.size) {
            val nextStart = sorted[i].startMinute.coerceIn(0, MINUTES_PER_DAY)
            val nextEnd = sorted[i].endMinute.coerceIn(0, MINUTES_PER_DAY)
            if (nextStart <= currentEnd) {
                currentEnd = maxOf(currentEnd, nextEnd)
            } else {
                merged.add(currentStart to currentEnd)
                currentStart = nextStart
                currentEnd = nextEnd
            }
        }
        merged.add(currentStart to currentEnd)
        return merged
    }

    private fun buildEvent(
        location: ReminderLocation,
        date: LocalDate,
        dayYyyymmdd: Long,
        minute: Int,
        type: ReminderEventType,
        leadMillis: Long,
    ): ReminderEvent {
        val time = LocalTime.of(minute / 60, minute % 60)
        val eventAtMillis = date.atTime(time).atZone(KyivTime.zone).toInstant().toEpochMilli()
        val eventKey = listOf(location.id, dayYyyymmdd, minute, type.name).joinToString(KEY_SEPARATOR)
        val timeLabel = Instant.ofEpochMilli(eventAtMillis)
            .atZone(KyivTime.zone)
            .toLocalTime()
            .format(TIME_FORMATTER)
        return ReminderEvent(
            eventKey = eventKey,
            locationId = location.id,
            regionId = location.regionId,
            queueId = location.queueId,
            cityDisplayName = location.cityDisplayName,
            queueDisplayName = location.queueDisplayName,
            type = type,
            eventAtMillis = eventAtMillis,
            triggerAtMillis = eventAtMillis - leadMillis,
            eventTimeLabel = timeLabel,
        )
    }
}
