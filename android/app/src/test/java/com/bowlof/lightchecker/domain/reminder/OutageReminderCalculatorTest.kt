package com.bowlof.lightchecker.domain.reminder

import com.bowlof.lightchecker.domain.model.ReminderLeadTime
import com.bowlof.lightchecker.domain.time.KyivTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime

class OutageReminderCalculatorTest {

    private val today = LocalDate.of(2026, 12, 28)
    private val tomorrow = today.plusDays(1)
    private val todayYmd = KyivTime.toYyyymmdd(today)
    private val tomorrowYmd = KyivTime.toYyyymmdd(tomorrow)

    private fun clockAt(date: LocalDate, hour: Int, minute: Int): Clock {
        val instant = date.atTime(LocalTime.of(hour, minute)).atZone(KyivTime.zone).toInstant()
        return Clock.fixed(instant, KyivTime.zone)
    }

    private fun loc(id: Long = 1L, enabled: Boolean = true) = ReminderLocation(
        id = id,
        regionId = "kyiv",
        queueId = "1.1",
        cityDisplayName = "Kyiv",
        queueDisplayName = "1.1",
        notificationsEnabled = enabled,
    )

    private fun slot(day: Long, start: Int, end: Int) = ReminderSlot(
        regionId = "kyiv",
        queueId = "1.1",
        effectiveDateYyyymmdd = day,
        startMinute = start,
        endMinute = end,
    )

    @Test
    fun `returns empty when lead time is OFF`() {
        val clock = clockAt(today, 10, 0)
        val events = OutageReminderCalculator.computeEvents(
            locations = listOf(loc()),
            todaySlots = listOf(slot(todayYmd, 12 * 60, 14 * 60)),
            tomorrowSlots = emptyList(),
            leadTime = ReminderLeadTime.OFF,
            clock = clock,
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun `respects per-location notificationsEnabled flag`() {
        val clock = clockAt(today, 10, 0)
        val events = OutageReminderCalculator.computeEvents(
            locations = listOf(loc(enabled = false)),
            todaySlots = listOf(slot(todayYmd, 12 * 60, 14 * 60)),
            tomorrowSlots = emptyList(),
            leadTime = ReminderLeadTime.MIN_10,
            clock = clock,
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun `emits outage and restoration events with exact wall-clock labels`() {
        val clock = clockAt(today, 10, 0)
        val events = OutageReminderCalculator.computeEvents(
            locations = listOf(loc()),
            todaySlots = listOf(slot(todayYmd, 12 * 60, 14 * 60 + 30)),
            tomorrowSlots = emptyList(),
            leadTime = ReminderLeadTime.MIN_10,
            clock = clock,
        )
        assertEquals(2, events.size)
        assertEquals(ReminderEventType.OUTAGE, events[0].type)
        assertEquals("12:00", events[0].eventTimeLabel)
        assertEquals(10 * 60_000L, events[0].eventAtMillis - events[0].triggerAtMillis)
        assertEquals(ReminderEventType.RESTORATION, events[1].type)
        assertEquals("14:30", events[1].eventTimeLabel)
    }

    @Test
    fun `handles midnight wrap from tomorrow 00_05 minus 15m to today 23_50`() {
        val clock = clockAt(today, 23, 0)
        val events = OutageReminderCalculator.computeEvents(
            locations = listOf(loc()),
            todaySlots = emptyList(),
            tomorrowSlots = listOf(slot(tomorrowYmd, 5, 60)),
            leadTime = ReminderLeadTime.MIN_15,
            clock = clock,
        )
        val expectedTrigger = today.atTime(23, 50).atZone(KyivTime.zone).toInstant().toEpochMilli()
        val outage = events.first { it.type == ReminderEventType.OUTAGE }
        assertEquals(expectedTrigger, outage.triggerAtMillis)
        assertEquals("00:05", outage.eventTimeLabel)
    }

    @Test
    fun `suppresses midnight alert when today ends at 1440 and tomorrow starts at 0`() {
        val clock = clockAt(today, 20, 0)
        val events = OutageReminderCalculator.computeEvents(
            locations = listOf(loc()),
            todaySlots = listOf(slot(todayYmd, 22 * 60, KyivTime.MINUTES_PER_DAY)),
            tomorrowSlots = listOf(slot(tomorrowYmd, 0, 2 * 60)),
            leadTime = ReminderLeadTime.MIN_15,
            clock = clock,
        )
        assertEquals(listOf("22:00", "02:00"), events.map { it.eventTimeLabel })
        assertEquals(
            listOf(ReminderEventType.OUTAGE, ReminderEventType.RESTORATION),
            events.map { it.type },
        )
    }

    @Test
    fun `selectFutureToSchedule skips past and due alarms`() {
        val clock = clockAt(today, 11, 55)
        val nowMillis = clock.millis()
        val events = OutageReminderCalculator.computeEvents(
            locations = listOf(loc()),
            todaySlots = listOf(slot(todayYmd, 12 * 60, 14 * 60)),
            tomorrowSlots = emptyList(),
            leadTime = ReminderLeadTime.MIN_10,
            clock = clock,
        )
        val due = OutageReminderCalculator.selectDueForDelivery(events, nowMillis)
        assertEquals(1, due.size)
        assertEquals(ReminderEventType.OUTAGE, due[0].type)

        val next = OutageReminderCalculator.selectFutureToSchedule(events, nowMillis)
        assertNotNull(next)
        assertEquals(ReminderEventType.RESTORATION, next?.type)
    }

    @Test
    fun `selectDueForDelivery excludes events already past eventAtMillis`() {
        val clock = clockAt(today, 12, 0)
        val events = OutageReminderCalculator.computeEvents(
            locations = listOf(loc()),
            todaySlots = listOf(slot(todayYmd, 12 * 60, 14 * 60)),
            tomorrowSlots = emptyList(),
            leadTime = ReminderLeadTime.MIN_10,
            clock = clock,
        )
        val due = OutageReminderCalculator.selectDueForDelivery(events, clock.millis())
        assertTrue(due.isEmpty())
    }

    @Test
    fun `deduplicates delivered keys and prunes expired entries`() {
        val clock = clockAt(today, 10, 0)
        val initial = OutageReminderCalculator.computeEvents(
            locations = listOf(loc()),
            todaySlots = listOf(slot(todayYmd, 12 * 60, 14 * 60)),
            tomorrowSlots = emptyList(),
            leadTime = ReminderLeadTime.MIN_5,
            clock = clock,
        )
        val deliveredEntry = OutageReminderCalculator.encodeDeliveredKey(initial[0])
        val afterDedup = OutageReminderCalculator.computeEvents(
            locations = listOf(loc()),
            todaySlots = listOf(slot(todayYmd, 12 * 60, 14 * 60)),
            tomorrowSlots = emptyList(),
            leadTime = ReminderLeadTime.MIN_5,
            deliveredKeys = setOf(deliveredEntry),
            clock = clock,
        )
        assertEquals(1, afterDedup.size)
        assertEquals(ReminderEventType.RESTORATION, afterDedup[0].type)

        val expired = "1|20261227|600|OUTAGE@${clock.millis() - 1_000L}"
        val pruned = OutageReminderCalculator.pruneDeliveredKeys(
            setOf(deliveredEntry, expired),
            clock.millis(),
        )
        assertEquals(setOf(deliveredEntry), pruned)
    }

    @Test
    fun `notificationIdFor stays non-negative and within bounded range`() {
        val id = OutageReminderCalculator.notificationIdFor("1|20261228|720|OUTAGE", 2000)
        assertFalse(id < 2000)
        assertTrue(id < 102_000)
        assertNull(
            OutageReminderCalculator.selectFutureToSchedule(emptyList(), clockAt(today, 10, 0).millis()),
        )
    }
}
