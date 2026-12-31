package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

class IntervalDriftAnalyzerTest {

    // Fixed epoch so intervals are exact (the analyzer is clock-free).
    private val base = 1_700_000_000_000L

    private fun med(
        id: Long = 1,
        frequency: ScheduleType = ScheduleType.CUSTOM,
        customIntervalDays: Int = 56,
    ) = MedicationEntity(
        id = id,
        name = "Test Biologic",
        dosage = "40mg",
        frequency = frequency,
        customIntervalDays = customIntervalDays,
        deviceType = DeviceType.PEN,
    )

    private fun log(medicationId: Long, daysAgo: Long) = InjectionLogEntity(
        medicationId = medicationId,
        timestamp = base - TimeUnit.DAYS.toMillis(daysAgo),
        site = InjectionSite.ABDOMEN_LEFT,
        dosageGiven = "40mg",
    )

    @Test
    fun `returns null for AS_NEEDED schedule`() {
        val result = IntervalDriftAnalyzer.analyze(
            listOf(log(1, 60), log(1, 4)),
            med(frequency = ScheduleType.AS_NEEDED),
        )
        assertNull(result)
    }

    @Test
    fun `insufficient data with fewer than two logs`() {
        val result = IntervalDriftAnalyzer.analyze(listOf(log(1, 10)), med())
        assertEquals(IntervalDriftAnalyzer.Status.INSUFFICIENT_DATA, result?.status)
        assertEquals(0, result?.completedIntervals)
        assertEquals(56, result?.prescribedDays)
    }

    @Test
    fun `running short when intervals are shorter than prescribed`() {
        // Prescribed 56d; actual intervals ~50d (6 short) -> RUNNING_SHORT.
        val logs = listOf(log(1, 150), log(1, 100), log(1, 50))
        val result = IntervalDriftAnalyzer.analyze(logs, med())
        assertEquals(IntervalDriftAnalyzer.Status.RUNNING_SHORT, result?.status)
        assertEquals(2, result?.completedIntervals)
        assertEquals(50, result?.latestIntervalDays)
        assertEquals(-6, result?.latestDriftDays)
    }

    @Test
    fun `running long when intervals are longer than prescribed`() {
        // Prescribed 56d; actual ~62d -> RUNNING_LONG.
        val logs = listOf(log(1, 186), log(1, 124), log(1, 62))
        val result = IntervalDriftAnalyzer.analyze(logs, med())
        assertEquals(IntervalDriftAnalyzer.Status.RUNNING_LONG, result?.status)
        assertEquals(62, result?.latestIntervalDays)
        assertEquals(6, result?.latestDriftDays)
    }

    @Test
    fun `on track when within tolerance`() {
        // Prescribed 56d; actual 56d -> ON_TRACK.
        val logs = listOf(log(1, 112), log(1, 56))
        val result = IntervalDriftAnalyzer.analyze(logs, med())
        assertEquals(IntervalDriftAnalyzer.Status.ON_TRACK, result?.status)
        assertEquals(56, result?.latestIntervalDays)
        assertEquals(0, result?.latestDriftDays)
    }

    @Test
    fun `filters logs by medication`() {
        // Med 1 has a 56d interval; med 2's logs must be ignored.
        val logs = listOf(log(1, 112), log(1, 56), log(2, 100), log(2, 40))
        val result = IntervalDriftAnalyzer.analyze(logs, med(id = 1))
        assertEquals(1, result?.completedIntervals)
        assertEquals(IntervalDriftAnalyzer.Status.ON_TRACK, result?.status)
    }

    @Test
    fun `sorts unsorted logs before computing intervals`() {
        // Passed newest-first; the analyzer must sort before differencing.
        val logs = listOf(log(1, 56), log(1, 112))
        val result = IntervalDriftAnalyzer.analyze(logs, med())
        assertEquals(56, result?.latestIntervalDays)
        assertEquals(IntervalDriftAnalyzer.Status.ON_TRACK, result?.status)
    }

    @Test
    fun `zero logs yields insufficient data`() {
        val result = IntervalDriftAnalyzer.analyze(emptyList(), med())
        assertEquals(IntervalDriftAnalyzer.Status.INSUFFICIENT_DATA, result?.status)
        assertEquals(0, result?.completedIntervals)
        assertEquals(56, result?.prescribedDays)
    }

    @Test
    fun `duplicate timestamps produce a zero-day interval`() {
        // Two doses at the same instant: pathological but loggable, and must not
        // divide by zero or crash the analyzer.
        val logs = listOf(
            InjectionLogEntity(medicationId = 1, timestamp = base, site = InjectionSite.ABDOMEN_LEFT, dosageGiven = "40mg"),
            InjectionLogEntity(medicationId = 1, timestamp = base, site = InjectionSite.ABDOMEN_RIGHT, dosageGiven = "40mg"),
        )
        val result = IntervalDriftAnalyzer.analyze(logs, med())
        assertEquals(1, result?.completedIntervals)
        assertEquals(0, result?.latestIntervalDays)
        assertEquals(-56, result?.latestDriftDays)
        assertEquals(IntervalDriftAnalyzer.Status.RUNNING_SHORT, result?.status)
    }

    @Test
    fun `intervals round to the nearest day instead of truncating`() {
        // 58.6d + 57.6d intervals: rounding gives 59 + 58 (average 58.5, drift +2.5 ->
        // RUNNING_LONG); the old truncation gave 58 + 57 (average 57.5, ON_TRACK) — a
        // status flip caused purely by the measurement.
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val t0 = base - 120 * dayMs
        val t1 = t0 + (dayMs * 586) / 10
        val t2 = t1 + (dayMs * 576) / 10
        val logs = listOf(
            InjectionLogEntity(medicationId = 1, timestamp = t0, site = InjectionSite.ABDOMEN_LEFT, dosageGiven = "40mg"),
            InjectionLogEntity(medicationId = 1, timestamp = t1, site = InjectionSite.ABDOMEN_LEFT, dosageGiven = "40mg"),
            InjectionLogEntity(medicationId = 1, timestamp = t2, site = InjectionSite.ABDOMEN_LEFT, dosageGiven = "40mg"),
        )
        val result = IntervalDriftAnalyzer.analyze(logs, med())
        assertEquals(IntervalDriftAnalyzer.Status.RUNNING_LONG, result?.status)
        assertEquals(2, result?.completedIntervals)
        assertEquals(58, result?.latestIntervalDays)
        assertEquals(2, result?.latestDriftDays)
    }
}
