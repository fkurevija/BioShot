package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import java.time.Clock
import java.util.concurrent.TimeUnit

/**
 * Pure dose interval math and next-dose timing.
 *
 * No Android UI or ViewModel dependencies. [clock] is injected into [millisUntilNextDose] so the
 * "now" side of the countdown is deterministic in unit tests.
 */
object DoseSchedule {

    /** Interval in days for a schedule. CUSTOM is returned verbatim; callers validate it. */
    fun intervalDays(scheduleType: ScheduleType, customIntervalDays: Int): Int = when (scheduleType) {
        ScheduleType.DAILY -> 1
        ScheduleType.WEEKLY -> 7
        ScheduleType.BIWEEKLY -> 14
        ScheduleType.MONTHLY -> 30
        ScheduleType.AS_NEEDED, ScheduleType.UNKNOWN -> 0
        ScheduleType.CUSTOM -> customIntervalDays
    }

    /**
     * Parses a custom interval. Returns null for blank, non-numeric or non-positive input so the
     * caller can surface an error instead of silently coercing the value to one day.
     */
    fun parseCustomIntervalDays(numberText: String, daysMultiplier: Int): Int? {
        val value = numberText.trim().toIntOrNull() ?: return null
        if (value <= 0 || daysMultiplier <= 0) return null
        return value * daysMultiplier
    }

    /** Splits a day count into a (number, multiplier) pair, preferring months then weeks. */
    fun splitIntervalDays(days: Int): Pair<Int, Int>? = when {
        days <= 0 -> null
        days % 30 == 0 -> (days / 30) to 30
        days % 7 == 0 -> (days / 7) to 7
        else -> days to 1
    }

    fun nextDoseTime(
        lastInjectionAt: Long,
        scheduleType: ScheduleType,
        customIntervalDays: Int,
    ): Long = ScheduleEngine.calculateNextInjection(
        lastInjectionDate = lastInjectionAt,
        scheduleType = scheduleType,
        customIntervalDays = customIntervalDays,
    ).nextTimestamp

    fun millisUntilNextDose(
        lastInjectionAt: Long,
        scheduleType: ScheduleType,
        customIntervalDays: Int,
        clock: Clock = Clock.systemDefaultZone(),
    ): Long = nextDoseTime(lastInjectionAt, scheduleType, customIntervalDays) - clock.millis()

    /** Whole days and remaining whole hours in a positive countdown; negative time is clamped. */
    fun countdownParts(millisRemaining: Long): Pair<Long, Long> {
        val positive = millisRemaining.coerceAtLeast(0L)
        return TimeUnit.MILLISECONDS.toDays(positive) to (TimeUnit.MILLISECONDS.toHours(positive) % 24)
    }
}
