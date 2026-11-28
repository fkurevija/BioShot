package com.combustiblelemonlabs.bioshot.feature.medication

import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.schedule.DoseSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real assertions over the medication wizard presets and unit conversions. */
class MedicationSetupConstantsTest {

    @Test
    fun `biologic presets keep their names dosages schedules and day counts`() {
        assertEquals(6, BIOLOGIC_PRESETS.size)
        assertEquals(
            listOf(
                BiologicPreset("Humira (Adalimumab)", "40mg", ScheduleType.BIWEEKLY, 14),
                BiologicPreset("Enbrel (Etanercept)", "50mg", ScheduleType.WEEKLY, 7),
                BiologicPreset("Stelara (Ustekinumab)", "45mg", ScheduleType.CUSTOM, 84),
                BiologicPreset("Cosentyx (Secukinumab)", "300mg", ScheduleType.WEEKLY, 7),
                BiologicPreset("Dupixent (Dupilumab)", "300mg", ScheduleType.BIWEEKLY, 14),
                BiologicPreset("Simponi (Golimumab)", "50mg", ScheduleType.CUSTOM, 28),
            ),
            BIOLOGIC_PRESETS,
        )
        assertTrue(BIOLOGIC_PRESETS.all { it.defaultDays > 0 })
        assertEquals(
            listOf("Stelara (Ustekinumab)", "Simponi (Golimumab)"),
            BIOLOGIC_PRESETS.filter { it.scheduleType == ScheduleType.CUSTOM }.map { it.name },
        )
        assertEquals(
            listOf(84, 28),
            BIOLOGIC_PRESETS.filter { it.scheduleType == ScheduleType.CUSTOM }.map { it.defaultDays },
        )
    }

    @Test
    fun `GLP1 presets use weekly intervals except the daily liraglutide entry`() {
        assertEquals(4, GLP1_PRESETS.size)
        assertEquals(
            listOf("Mounjaro / Zepbound (Tirzepatide)", "Wegovy / Ozempic (Semaglutide)", "Retatrutide", "Saxenda (Liraglutide)"),
            GLP1_PRESETS.map { it.name },
        )
        assertEquals(listOf("2.5mg", "0.25mg", "2mg", "0.6mg"), GLP1_PRESETS.map { it.defaultDosage })
        assertEquals(
            listOf(ScheduleType.WEEKLY, ScheduleType.WEEKLY, ScheduleType.WEEKLY, ScheduleType.DAILY),
            GLP1_PRESETS.map { it.scheduleType },
        )
        assertEquals(
            listOf(7, 7, 7, 1),
            GLP1_PRESETS.map { it.defaultDays },
        )
        assertEquals(BiologicPreset("Saxenda (Liraglutide)", "0.6mg", ScheduleType.DAILY, 1), GLP1_PRESETS.last())
    }

    @Test
    fun `frequency preset labels schedule types and default days match the wizard`() {
        assertEquals(6, FrequencyPreset.entries.size)
        assertEquals(
            listOf("Daily", "Weekly (Every 7 days)", "Every 2 Weeks (Biweekly)", "Monthly", "As Needed / Manual", "Custom..."),
            FrequencyPreset.entries.map { it.label },
        )
        assertEquals(
            listOf(
                ScheduleType.DAILY, ScheduleType.WEEKLY, ScheduleType.BIWEEKLY,
                ScheduleType.MONTHLY, ScheduleType.AS_NEEDED, ScheduleType.CUSTOM,
            ),
            FrequencyPreset.entries.map { it.scheduleType },
        )
        assertEquals(listOf(1, 7, 14, 30, 0, 28), FrequencyPreset.entries.map { it.defaultDays })
        assertEquals(0, FrequencyPreset.valueOf("AS_NEEDED").defaultDays)
        assertEquals("Custom...", FrequencyPreset.CUSTOM.label)
    }

    @Test
    fun `custom unit multipliers convert the entered number into real day counts`() {
        assertEquals(3, CustomUnit.entries.size)
        assertEquals(listOf("Days", "Weeks", "Months"), CustomUnit.entries.map { it.label })
        assertEquals(listOf(1, 7, 30), CustomUnit.entries.map { it.daysMultiplier })
        assertEquals(2, DoseSchedule.parseCustomIntervalDays("2", CustomUnit.DAYS.daysMultiplier))
        assertEquals(14, DoseSchedule.parseCustomIntervalDays("2", CustomUnit.WEEKS.daysMultiplier))
        assertEquals(60, DoseSchedule.parseCustomIntervalDays("2", CustomUnit.MONTHS.daysMultiplier))
        assertEquals(CustomUnit.WEEKS, CustomUnit.valueOf("WEEKS"))
    }

    @Test
    fun `biologic preset value semantics and copies behave like a data class`() {
        val preset = BiologicPreset("Humira (Adalimumab)", "40mg", ScheduleType.BIWEEKLY, 14)
        val (name, dosage, schedule, days) = preset
        assertEquals("Humira (Adalimumab)", name)
        assertEquals("40mg", dosage)
        assertEquals(ScheduleType.BIWEEKLY, schedule)
        assertEquals(14, days)
        assertEquals(preset, preset.copy())
        assertEquals(BIOLOGIC_PRESETS.first(), preset)
        assertEquals("80mg", preset.copy(defaultDosage = "80mg").defaultDosage)
        assertNotEquals(preset, preset.copy(defaultDays = 28))
    }
}
