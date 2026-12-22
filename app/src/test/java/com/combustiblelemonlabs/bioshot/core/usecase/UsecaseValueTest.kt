package com.combustiblelemonlabs.bioshot.core.usecase

import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.ReminderUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Value semantics of the Android-independent reminder scheduling boundary. */
class UsecaseValueTest {

    @Test
    fun `backup conflict strategies expose only the supported values`() {
        assertEquals(listOf("OVERWRITE", "MERGE", "SKIP"), BackupConflictStrategy.entries.map { it.name })
        BackupConflictStrategy.entries.forEach {
            assertEquals(it, BackupConflictStrategy.valueOf(it.name))
        }
    }

    @Test
    fun `reminder schedule request keeps every field including the optional time override`() {
        val reminders = listOf(CustomReminder(id = "r1", amount = 2, unit = ReminderUnit.WEEKS))
        val request = ReminderScheduleRequest(
            medicationId = 12L,
            nextDoseTimeMs = 99L,
            medicationName = "Humira",
            dosage = "40mg",
            reminders = reminders,
            preferredHour = 8,
            preferredMinute = 45,
        )
        assertEquals(12L, request.medicationId)
        assertEquals(99L, request.nextDoseTimeMs)
        assertEquals("Humira", request.medicationName)
        assertEquals("40mg", request.dosage)
        assertEquals(reminders, request.reminders)
        assertEquals(8, request.preferredHour)
        assertEquals(45, request.preferredMinute)

        val defaults = ReminderScheduleRequest(
            medicationId = 1L,
            nextDoseTimeMs = 2L,
            medicationName = "Enbrel",
            dosage = "50mg",
            reminders = emptyList(),
        )
        assertEquals(-1, defaults.preferredHour)
        assertEquals(-1, defaults.preferredMinute)
        assertEquals(request, request.copy())
        assertEquals(0, request.copy(preferredHour = 0).preferredHour)
        assertNotEquals(request, defaults)
    }
}
