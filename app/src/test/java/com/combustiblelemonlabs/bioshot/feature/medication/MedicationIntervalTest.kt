package com.combustiblelemonlabs.bioshot.feature.medication

import com.combustiblelemonlabs.bioshot.core.schedule.DoseSchedule
import com.combustiblelemonlabs.bioshot.core.schedule.InductionNotes
import com.combustiblelemonlabs.bioshot.core.schedule.InductionPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic tests for the wizard's interval validation and induction edit round-trip. */
class MedicationIntervalTest {

    @Test
    fun `invalid custom intervals are rejected instead of coerced to one day`() {
        assertNull(DoseSchedule.parseCustomIntervalDays("", 7))
        assertNull(DoseSchedule.parseCustomIntervalDays("abc", 7))
        assertNull(DoseSchedule.parseCustomIntervalDays("0", 7))
        assertNull(DoseSchedule.parseCustomIntervalDays("-2", 7))
        assertNull(DoseSchedule.parseCustomIntervalDays("4", 0))
    }

    @Test
    fun `valid custom intervals are multiplied by the selected unit`() {
        assertEquals(28, DoseSchedule.parseCustomIntervalDays("4", 7))
        assertEquals(90, DoseSchedule.parseCustomIntervalDays(" 3 ", 30))
        assertEquals(10, DoseSchedule.parseCustomIntervalDays("10", 1))
    }

    @Test
    fun `splitIntervalDays prefers months then weeks then days`() {
        assertEquals(1 to 30, DoseSchedule.splitIntervalDays(30))
        assertEquals(12 to 7, DoseSchedule.splitIntervalDays(84))
        assertEquals(4 to 7, DoseSchedule.splitIntervalDays(28))
        assertEquals(10 to 1, DoseSchedule.splitIntervalDays(10))
        assertNull(DoseSchedule.splitIntervalDays(0))
        assertNull(DoseSchedule.splitIntervalDays(-7))
    }

    @Test
    fun `induction round trips through notes when saving then editing`() {
        val saved = InductionNotes.format(InductionPhase(true, "Weeks 0, 2, 4"), "Take with food")!!
        val (restored, plainNotes) = InductionNotes.parse(saved)

        assertTrue(restored.enabled)
        assertEquals("Weeks 0, 2, 4", restored.description)
        assertEquals("Take with food", plainNotes)
    }

    @Test
    fun `induction without other notes round trips`() {
        val saved = InductionNotes.format(InductionPhase(true, "Week 0 only"), "")
        assertEquals("Induction Phase: Week 0 only", saved)
        val (restored, plainNotes) = InductionNotes.parse(saved)
        assertTrue(restored.enabled)
        assertEquals("Week 0 only", restored.description)
        assertEquals("", plainNotes)
    }

    @Test
    fun `notes without induction leave the typed field disabled`() {
        val (restored, plainNotes) = InductionNotes.parse("Plain reminder")
        assertEquals(InductionNotes.default(), restored)
        assertEquals("Plain reminder", plainNotes)
        assertEquals("Plain reminder", InductionNotes.format(InductionNotes.default(), "Plain reminder"))
    }
}
