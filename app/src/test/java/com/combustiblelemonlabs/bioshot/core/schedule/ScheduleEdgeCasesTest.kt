package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Edge cases of the pure schedule engines that the happy-path tests do not reach. */
class ScheduleEdgeCasesTest {

    private val base = 1_700_000_000_000L

    private fun plusDays(timestamp: Long, days: Int) = Calendar.getInstance().apply {
        timeInMillis = timestamp
        add(Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    @Test
    fun `loading dose schedule advances through each interval then flips to maintenance`() {
        val intervals = listOf(7, 7, 14)

        val first = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.WEEKLY,
            loadingDoseIntervalsDays = intervals,
        )
        assertEquals(plusDays(base, 7), first.nextTimestamp)
        assertEquals(1, first.nextLoadingDoseIndex)
        assertFalse(first.isMaintenance)

        val second = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.WEEKLY,
            loadingDoseIntervalsDays = intervals,
            currentLoadingDoseIndex = 1,
        )
        assertEquals(plusDays(base, 7), second.nextTimestamp)
        assertEquals(2, second.nextLoadingDoseIndex)
        assertFalse(second.isMaintenance)

        val third = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.WEEKLY,
            loadingDoseIntervalsDays = intervals,
            currentLoadingDoseIndex = 2,
        )
        assertEquals(plusDays(base, 14), third.nextTimestamp)
        assertNull(third.nextLoadingDoseIndex)
        assertTrue(third.isMaintenance)
    }

    @Test
    fun `out of range and empty loading doses fall back to the standard interval`() {
        val outOfRange = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.WEEKLY,
            loadingDoseIntervalsDays = listOf(7, 14),
            currentLoadingDoseIndex = 2,
        )
        assertEquals(plusDays(base, 7), outOfRange.nextTimestamp)
        assertNull(outOfRange.nextLoadingDoseIndex)
        assertTrue(outOfRange.isMaintenance)

        val empty = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.BIWEEKLY,
            loadingDoseIntervalsDays = emptyList(),
        )
        assertEquals(plusDays(base, 14), empty.nextTimestamp)
        assertTrue(empty.isMaintenance)

        val single = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.DAILY,
            loadingDoseIntervalsDays = listOf(3),
        )
        assertEquals(plusDays(base, 3), single.nextTimestamp)
        assertNull(single.nextLoadingDoseIndex)
        assertTrue(single.isMaintenance)
    }

    @Test
    fun `custom intervals of zero or less are coerced to one day and as needed stays put`() {
        val zero = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.CUSTOM,
            customIntervalDays = 0,
        )
        assertEquals(plusDays(base, 1), zero.nextTimestamp)

        val negative = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.CUSTOM,
            customIntervalDays = -9,
        )
        assertEquals(plusDays(base, 1), negative.nextTimestamp)

        val asNeeded = ScheduleEngine.calculateNextInjection(
            lastInjectionDate = base,
            scheduleType = ScheduleType.AS_NEEDED,
            customIntervalDays = 99,
        )
        assertEquals(base, asNeeded.nextTimestamp)
        assertTrue(asNeeded.isMaintenance)
    }

    @Test
    fun `generated series follows loading doses into maintenance and empty counts produce nothing`() {
        val series = ScheduleEngine.generateUpcomingSchedules(
            baseDate = base,
            scheduleType = ScheduleType.WEEKLY,
            count = 4,
            loadingDoseIntervalsDays = listOf(7, 7, 14),
        )
        assertEquals(
            listOf(
                plusDays(base, 7),
                plusDays(plusDays(base, 7), 7),
                plusDays(plusDays(plusDays(base, 7), 7), 14),
                plusDays(plusDays(plusDays(plusDays(base, 7), 7), 14), 7),
            ),
            series,
        )
        assertTrue(
            ScheduleEngine.generateUpcomingSchedules(
                baseDate = base,
                scheduleType = ScheduleType.WEEKLY,
                count = 0,
            ).isEmpty(),
        )
    }

    @Test
    fun `schedule result value fields are readable and copyable`() {
        val result = ScheduleEngine.ScheduleResult(nextTimestamp = base)
        assertEquals(base, result.nextTimestamp)
        assertNull(result.nextLoadingDoseIndex)
        assertFalse(result.isMaintenance)

        val loading = ScheduleEngine.ScheduleResult(
            nextTimestamp = base + 1L,
            nextLoadingDoseIndex = 2,
            isMaintenance = true,
        )
        val (timestamp, index, maintenance) = loading
        assertEquals(base + 1L, timestamp)
        assertEquals(2, index)
        assertTrue(maintenance)
        assertEquals(loading, loading.copy())
        assertEquals(base, loading.copy(nextTimestamp = base).nextTimestamp)
    }

    @Test
    fun `dose schedule delegates next dose timing and keeps as needed static`() {
        assertEquals(plusDays(base, 7), DoseSchedule.nextDoseTime(base, ScheduleType.WEEKLY, 99))
        assertEquals(base, DoseSchedule.nextDoseTime(base, ScheduleType.AS_NEEDED, 99))
        assertEquals(plusDays(base, 1), DoseSchedule.nextDoseTime(base, ScheduleType.CUSTOM, 0))
        assertEquals(plusDays(base, 30), DoseSchedule.nextDoseTime(base, ScheduleType.MONTHLY, 1))
    }

    @Test
    fun `interval parsing and splitting cover boundary inputs`() {
        assertEquals(1, DoseSchedule.intervalDays(ScheduleType.DAILY, 99))
        assertEquals(14, DoseSchedule.intervalDays(ScheduleType.BIWEEKLY, 99))
        assertEquals(0, DoseSchedule.intervalDays(ScheduleType.AS_NEEDED, 99))
        assertEquals(99, DoseSchedule.intervalDays(ScheduleType.CUSTOM, 99))
        assertNull(DoseSchedule.parseCustomIntervalDays("   ", 1))
        assertNull(DoseSchedule.parseCustomIntervalDays("1.5", 7))
        assertNull(DoseSchedule.parseCustomIntervalDays("2", -1))
        assertEquals(7, DoseSchedule.parseCustomIntervalDays("+7", 1))
        assertEquals(1 to 1, DoseSchedule.splitIntervalDays(1))
        assertEquals(2 to 7, DoseSchedule.splitIntervalDays(14))
        assertEquals(2 to 30, DoseSchedule.splitIntervalDays(60))
        assertEquals(29 to 1, DoseSchedule.splitIntervalDays(29))
    }

    @Test
    fun `site rotation handles empty and duplicate histories`() {
        assertEquals(4, SiteRotation.RECENT_WINDOW)
        assertTrue(SiteRotation.recentSites(emptyList()).isEmpty())
        assertEquals(InjectionSite.ABDOMEN_LEFT, SiteRotation.recommendedSite(emptyList()))
        assertEquals(
            InjectionSite.THIGH_LEFT,
            SiteRotation.recommendedSite(
                listOf(InjectionSite.ABDOMEN_LEFT, InjectionSite.ABDOMEN_LEFT, InjectionSite.ABDOMEN_RIGHT),
                allSites = listOf(
                    InjectionSite.ABDOMEN_LEFT, InjectionSite.ABDOMEN_RIGHT,
                    InjectionSite.THIGH_LEFT,
                ),
            ),
        )
        assertFalse(SiteRotation.isRecent(InjectionSite.ARM_RIGHT, emptyList()))
        assertTrue(
            SiteRotation.isRecent(
                InjectionSite.ARM_RIGHT,
                listOf(InjectionSite.ARM_RIGHT, InjectionSite.ARM_RIGHT),
            ),
        )
    }

    @Test
    fun `induction notes parse and format cover blank prefix and disabled phases`() {
        assertEquals(InductionNotes.default(), InductionNotes.parse(null).first)
        assertEquals("", InductionNotes.parse(null).second)
        assertEquals(InductionNotes.default(), InductionNotes.parse("  ").first)
        assertEquals("", InductionNotes.parse("  ").second)
        // A prefix with no description is trimmed to "Induction Phase:" and stays plain notes.
        assertEquals(InductionNotes.default(), InductionNotes.parse("Induction Phase: ").first)
        assertEquals("Induction Phase:", InductionNotes.parse("Induction Phase:  ").second)
        assertTrue(InductionNotes.parse("Induction Phase: Week 0").first.enabled)

        val noSeparator = InductionNotes.parse("Induction Phase: Week 0")
        assertTrue(noSeparator.first.enabled)
        assertEquals("Week 0", noSeparator.first.description)
        assertEquals("", noSeparator.second)

        val emptyDescription = InductionNotes.parse("Induction Phase:  . Take with food")
        assertEquals(InductionNotes.default(), emptyDescription.first)
        assertEquals("Take with food", emptyDescription.second)

        val padded = InductionNotes.parse("  Induction Phase: Weeks 0, 2.   Evening dose  ")
        assertEquals("Weeks 0, 2", padded.first.description)
        assertEquals("Evening dose", padded.second)

        assertNull(InductionNotes.format(InductionPhase(true, "   "), "  "))
        assertNull(InductionNotes.format(InductionPhase(false, "Weeks 0, 2"), ""))
        assertEquals(
            "Evening dose",
            InductionNotes.format(InductionPhase(false, "Weeks 0, 2"), "  Evening dose  "),
        )
        assertEquals(
            "Induction Phase: Week 0",
            InductionNotes.format(InductionPhase(true, " Week 0 "), ""),
        )
        assertEquals(InductionPhase(false, InductionNotes.DEFAULT_DESCRIPTION), InductionNotes.default())
    }
}
