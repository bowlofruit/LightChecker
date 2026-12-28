package com.bowlof.lightchecker.domain.time

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

object KyivTime {
    const val MINUTES_PER_DAY = 24 * 60
    private const val MIN_DELAY_MS = 1_000L

    val zone: ZoneId = ZoneId.of("Europe/Kyiv")
    private val ymd = DateTimeFormatter.BASIC_ISO_DATE

    fun zonedNow(clock: Clock = Clock.system(zone)): ZonedDateTime =
        ZonedDateTime.now(clock.withZone(zone))

    fun localDateNow(clock: Clock = Clock.system(zone)): LocalDate =
        LocalDate.now(clock.withZone(zone))

    fun currentMinuteOfDay(clock: Clock = Clock.system(zone)): Int {
        val now = zonedNow(clock)
        return now.hour * 60 + now.minute
    }

    fun toYyyymmdd(date: LocalDate): Long = date.format(ymd).toLong()

    fun todayYyyymmdd(clock: Clock = Clock.system(zone)): Long = toYyyymmdd(localDateNow(clock))

    fun tomorrowYyyymmdd(clock: Clock = Clock.system(zone)): Long =
        toYyyymmdd(localDateNow(clock).plusDays(1))

    fun nextSlotBoundaryTriggerAtMillis(
        boundaryMinutes: Iterable<Int>,
        extraSeconds: Long = 1L,
        clock: Clock = Clock.system(zone),
    ): Long {
        val now = zonedNow(clock)
        val nowMinute = now.hour * 60 + now.minute
        val nextMinute = boundaryMinutes
            .filter { it > nowMinute && it < MINUTES_PER_DAY }
            .minOrNull()
            ?: MINUTES_PER_DAY
        val date = now.toLocalDate()
        val triggerDateTime = if (nextMinute == MINUTES_PER_DAY) {
            date.plusDays(1).atStartOfDay(zone)
        } else {
            date.atTime(nextMinute / 60, nextMinute % 60).atZone(zone)
        }
        return triggerDateTime
            .plusSeconds(extraSeconds)
            .toInstant()
            .toEpochMilli()
    }

    fun millisUntilNextSlotBoundary(
        boundaryMinutes: Iterable<Int>,
        extraSeconds: Long = 1L,
        clock: Clock = Clock.system(zone),
    ): Long {
        val triggerAt = nextSlotBoundaryTriggerAtMillis(boundaryMinutes, extraSeconds, clock)
        return (triggerAt - clock.millis()).coerceAtLeast(MIN_DELAY_MS)
    }

    fun millisUntilNextMidnight(clock: Clock = Clock.system(zone)): Long =
        millisUntilNextSlotBoundary(emptyList(), extraSeconds = 1L, clock = clock)

    fun observeLocalDate(clock: Clock = Clock.system(zone)): Flow<LocalDate> = flow {
        emit(localDateNow(clock))
        while (true) {
            delay(millisUntilNextMidnight(clock))
            emit(localDateNow(clock))
        }
    }.distinctUntilChanged()
}
