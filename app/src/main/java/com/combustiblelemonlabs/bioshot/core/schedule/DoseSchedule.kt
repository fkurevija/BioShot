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

    /**
     * Interval in days for a schedule. CUSTOM is returned verbatim; callers validate it.
     *
     * MONTHLY -> 30 is a deliberate approximation: [ScheduleEngine] advances MONTHLY doses by
     * Calendar.MONTH (28-31 real days), so exact calendar-month dosing shows up to ±2d of
     * apparent drift against this scalar baseline. That error is absorbed by
     * [IntervalDriftAnalyzer.ON_TRACK_TOLERANCE_DAYS]; a scalar interval cannot be
     * calendar-aware, and the two engines disagreeing on "a month" is accepted by design.
     */
    fun intervalDays(scheduleType: ScheduleType, customIntervalDays: Int): Int = when (scheduleType) {
        ScheduleType.DAILY -> 1
        ScheduleType.WEEKLY -> 7
        ScheduleType.BIWEEKLY -> 14
        ScheduleType.MONTHLY -> 30
        ScheduleType.AS_NEEDED -> 0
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

    /** Position within the current dosing interval, for a "Day X of Y" indicator. */
    data class IntervalProgress(
        /** 1-based day within the interval; the dose day itself is day 1. */
        val dayOfInterval: Int,
        /** Total interval length in days. */
        val totalDays: Int,
        /** [dayOfInterval] / [totalDays], in (0, 1]. */
        val fraction: Float,
    )

    /**
     * Derives where the user is within the current dosing interval from the last dose instant.
     * Uses whole 24-hour blocks from [lastInjectionAt] (instants, never local-midnight
     * boundaries) so the value is monotonic and clock-change safe. [intervalDays] <= 0
     * (e.g. AS_NEEDED) yields null — there is no interval to track. An overdue dose clamps to
     * the final day instead of overflowing, and a future last-dose timestamp (clock skew)
     * clamps to day 1.
     */
    fun intervalProgress(
        lastInjectionAt: Long,
        intervalDays: Int,
        clock: Clock = Clock.systemDefaultZone(),
    ): IntervalProgress? {
        if (intervalDays <= 0) return null
        val elapsedMillis = (clock.millis() - lastInjectionAt).coerceAtLeast(0L)
        val dayIndex = (elapsedMillis / TimeUnit.DAYS.toMillis(1)).toInt() + 1
        val day = dayIndex.coerceIn(1, intervalDays)
        return IntervalProgress(
            dayOfInterval = day,
            totalDays = intervalDays,
            fraction = day.toFloat() / intervalDays,
        )
    }
}
