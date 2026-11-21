package com.bowlof.lightchecker.presentation.util

import com.bowlof.lightchecker.domain.model.OutageInterval
import com.bowlof.lightchecker.domain.time.KyivTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object OutageIntervalFormatter {

    private val timeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.forLanguageTag("uk"))

    fun format(interval: OutageInterval): String =
        "${formatMinute(interval.startMinute)}–${formatMinute(interval.endMinute)}"

    private fun formatMinute(minute: Int): String {
        if (minute >= KyivTime.MINUTES_PER_DAY) return "24:00"
        val time = LocalTime.ofSecondOfDay(minute.coerceIn(0, KyivTime.MINUTES_PER_DAY - 1) * 60L)
        return time.format(timeFormatter)
    }
}
