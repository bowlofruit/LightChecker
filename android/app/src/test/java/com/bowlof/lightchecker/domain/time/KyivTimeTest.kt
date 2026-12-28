package com.bowlof.lightchecker.domain.time

import com.bowlof.lightchecker.widget.SlotState
import com.bowlof.lightchecker.widget.slotStateFor
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class KyivTimeTest {

    @Test
    fun `nextSlotBoundaryTriggerAtMillis returns next boundary after nowMinute`() {
        val now = ZonedDateTime.of(LocalDate.of(2026, 6, 15), LocalTime.of(10, 0), KyivTime.zone)
        val clock = Clock.fixed(now.toInstant(), KyivTime.zone)
        val trigger = KyivTime.nextSlotBoundaryTriggerAtMillis(
            boundaryMinutes = listOf(480, 600, 720),
            extraSeconds = 2L,
            clock = clock,
        )
        val expected = ZonedDateTime.of(LocalDate.of(2026, 6, 15), LocalTime.of(12, 0, 2), KyivTime.zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun `nextSlotBoundaryTriggerAtMillis rolls over to Kyiv midnight when no boundaries left`() {
        val now = ZonedDateTime.of(LocalDate.of(2026, 6, 15), LocalTime.of(22, 30), KyivTime.zone)
        val clock = Clock.fixed(now.toInstant(), KyivTime.zone)
        val trigger = KyivTime.nextSlotBoundaryTriggerAtMillis(
            boundaryMinutes = listOf(600, 1350),
            extraSeconds = 2L,
            clock = clock,
        )
        val expected = LocalDate.of(2026, 6, 16)
            .atStartOfDay(KyivTime.zone)
            .plusSeconds(2L)
            .toInstant()
            .toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun `nextSlotBoundaryTriggerAtMillis uses wall-clock time on Kyiv spring-forward DST day`() {
        // 2026-03-29: clocks jump from 03:00 EET to 04:00 EEST in Europe/Kyiv
        val now = ZonedDateTime.of(LocalDate.of(2026, 3, 29), LocalTime.of(1, 0), KyivTime.zone)
        val clock = Clock.fixed(now.toInstant(), KyivTime.zone)
        val trigger = KyivTime.nextSlotBoundaryTriggerAtMillis(
            boundaryMinutes = listOf(300), // 05:00 wall-clock
            extraSeconds = 1L,
            clock = clock,
        )
        val expected = ZonedDateTime.of(LocalDate.of(2026, 3, 29), LocalTime.of(5, 0, 1), KyivTime.zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun `nextSlotBoundaryTriggerAtMillis uses wall-clock time on Kyiv fall-back DST day`() {
        // 2026-10-25: clocks fall back from 04:00 EEST to 03:00 EET in Europe/Kyiv
        val now = ZonedDateTime.of(LocalDate.of(2026, 10, 25), LocalTime.of(1, 0), KyivTime.zone)
        val clock = Clock.fixed(now.toInstant(), KyivTime.zone)
        val trigger = KyivTime.nextSlotBoundaryTriggerAtMillis(
            boundaryMinutes = listOf(300), // 05:00 wall-clock
            extraSeconds = 1L,
            clock = clock,
        )
        val expected = ZonedDateTime.of(LocalDate.of(2026, 10, 25), LocalTime.of(5, 0, 1), KyivTime.zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun `slotStateFor transitions from UPCOMING to ACTIVE to PAST at exact minute boundaries`() {
        val start = 600
        val end = 720
        assertEquals(SlotState.UPCOMING, slotStateFor(start, end, nowMinute = 599, isTomorrow = false))
        assertEquals(SlotState.ACTIVE, slotStateFor(start, end, nowMinute = 600, isTomorrow = false))
        assertEquals(SlotState.ACTIVE, slotStateFor(start, end, nowMinute = 719, isTomorrow = false))
        assertEquals(SlotState.PAST, slotStateFor(start, end, nowMinute = 720, isTomorrow = false))
        assertEquals(SlotState.PAST, slotStateFor(start, end, nowMinute = 721, isTomorrow = false))
        assertEquals(SlotState.UPCOMING, slotStateFor(start, end, nowMinute = 720, isTomorrow = true))
    }
}
