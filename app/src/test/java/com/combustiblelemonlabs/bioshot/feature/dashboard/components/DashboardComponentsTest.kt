package com.combustiblelemonlabs.bioshot.feature.dashboard.components

import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.schedule.DoseSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Deterministic tests for the pure helpers behind the dashboard countdown. */
class DashboardComponentsTest {

    @Test
    fun `countdownParts splits whole days and remaining hours`() {
        val millis = TimeUnit.DAYS.toMillis(2) + TimeUnit.HOURS.toMillis(5) + TimeUnit.MINUTES.toMillis(30)
        val (days, hours) = DoseSchedule.countdownParts(millis)
        assertEquals(2L, days)
        assertEquals(5L, hours)
    }

    @Test
    fun `countdownParts clamps negative and sub-day durations`() {
        assertEquals(0L to 0L, DoseSchedule.countdownParts(-1L))
        assertEquals(0L to 23L, DoseSchedule.countdownParts(TimeUnit.HOURS.toMillis(23)))
    }

    @Test
    fun `intervalDays maps each schedule type without coercing custom`() {
        assertEquals(1, DoseSchedule.intervalDays(ScheduleType.DAILY, 99))
        assertEquals(7, DoseSchedule.intervalDays(ScheduleType.WEEKLY, 99))
        assertEquals(14, DoseSchedule.intervalDays(ScheduleType.BIWEEKLY, 99))
        assertEquals(30, DoseSchedule.intervalDays(ScheduleType.MONTHLY, 99))
        assertEquals(0, DoseSchedule.intervalDays(ScheduleType.AS_NEEDED, 99))
        assertEquals(45, DoseSchedule.intervalDays(ScheduleType.CUSTOM, 45))
    }

    @Test
    fun `intervalProgress maps elapsed whole days onto a 1-based day within the interval`() {
        val lastInjection = 1_700_000_000_000L
        fun progressAt(elapsedDays: Long, intervalDays: Int = 14) = DoseSchedule.intervalProgress(
            lastInjectionAt = lastInjection,
            intervalDays = intervalDays,
            clock = Clock.fixed(
                Instant.ofEpochMilli(lastInjection + TimeUnit.DAYS.toMillis(elapsedDays)),
                ZoneOffset.UTC,
            ),
        )!!

        // Dose day itself is day 1, even mid-day.
        val sameDay = DoseSchedule.intervalProgress(
            lastInjectionAt = lastInjection,
            intervalDays = 14,
            clock = Clock.fixed(
                Instant.ofEpochMilli(lastInjection + TimeUnit.HOURS.toMillis(23)),
                ZoneOffset.UTC,
            ),
        )!!
        assertEquals(1, sameDay.dayOfInterval)
        assertEquals(14, sameDay.totalDays)

        assertEquals(1, progressAt(0).dayOfInterval)
        assertEquals(2, progressAt(1).dayOfInterval)
        assertEquals(9, progressAt(8).dayOfInterval)
        assertEquals(14, progressAt(13).dayOfInterval)
        assertEquals(14f / 14f, progressAt(13).fraction, 0.0001f)
        assertEquals(1f / 14f, progressAt(0).fraction, 0.0001f)
    }

    @Test
    fun `intervalProgress clamps overdue doses and future timestamps`() {
        val lastInjection = 1_700_000_000_000L
        fun progressAt(elapsedDays: Long) = DoseSchedule.intervalProgress(
            lastInjectionAt = lastInjection,
            intervalDays = 7,
            clock = Clock.fixed(
                Instant.ofEpochMilli(lastInjection + TimeUnit.DAYS.toMillis(elapsedDays)),
                ZoneOffset.UTC,
            ),
        )!!

        // Overdue clamps to the final day instead of overflowing.
        assertEquals(7, progressAt(30).dayOfInterval)
        assertEquals(1f, progressAt(30).fraction, 0.0001f)
        // Clock skew (last dose in the future) clamps to day 1.
        assertEquals(1, progressAt(-5).dayOfInterval)
    }

    @Test
    fun `intervalProgress is null when the schedule has no interval`() {
        assertNull(
            DoseSchedule.intervalProgress(
                lastInjectionAt = 1_700_000_000_000L,
                intervalDays = 0, // AS_NEEDED
                clock = Clock.fixed(Instant.ofEpochMilli(1_700_000_000_000L), ZoneOffset.UTC),
            )
        )
        assertNull(
            DoseSchedule.intervalProgress(
                lastInjectionAt = 1_700_000_000_000L,
                intervalDays = -3,
                clock = Clock.fixed(Instant.ofEpochMilli(1_700_000_000_000L), ZoneOffset.UTC),
            )
        )
    }

    @Test
    fun `millisUntilNextDose uses the injected clock rather than the system clock`() {
        val lastInjection = 1_700_000_000_000L
        val now = lastInjection + TimeUnit.DAYS.toMillis(3)
        val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)

        val expectedNext = Calendar.getInstance().apply {
            timeInMillis = lastInjection
            add(Calendar.DAY_OF_YEAR, 7)
        }.timeInMillis

        val result = DoseSchedule.millisUntilNextDose(
            lastInjectionAt = lastInjection,
            scheduleType = ScheduleType.WEEKLY,
            customIntervalDays = 7,
            clock = clock,
        )

        assertEquals(expectedNext - now, result)
        assertEquals(TimeUnit.DAYS.toMillis(4), result)
    }
}
