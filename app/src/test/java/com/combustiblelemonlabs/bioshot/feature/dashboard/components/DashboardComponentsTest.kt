package com.combustiblelemonlabs.bioshot.feature.dashboard.components

import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.schedule.DoseSchedule
import org.junit.Assert.assertEquals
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
