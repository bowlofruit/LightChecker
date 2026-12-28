package com.bowlof.lightchecker.domain.model

enum class ReminderLeadTime(val minutes: Int) {
    OFF(0),
    MIN_5(5),
    MIN_10(10),
    MIN_15(15),
    ;

    val isEnabled: Boolean get() = minutes > 0

    companion object {
        fun fromMinutes(minutes: Int): ReminderLeadTime =
            entries.firstOrNull { it.minutes == minutes } ?: OFF
    }
}
