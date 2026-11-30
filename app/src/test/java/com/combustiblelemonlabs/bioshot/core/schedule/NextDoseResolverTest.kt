package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/** Pins that the dashboard's next dose is keyed by medicationId, not by list position. */
class NextDoseResolverTest {
    private val base = 1_700_000_000_000L

    private fun plusDays(timestamp: Long, days: Int) = Calendar.getInstance().apply {
        timeInMillis = timestamp
        add(Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    private fun medication(id: Long, name: String, createdAt: Long = base) = MedicationEntity(
        id = id,
        name = name,
        dosage = "40mg",
        frequency = ScheduleType.WEEKLY,
        deviceType = DeviceType.PEN,
        createdAt = createdAt,
    )

    private fun log(id: Long, medicationId: Long, timestamp: Long) = InjectionLogEntity(
        id = id,
        medicationId = medicationId,
        timestamp = timestamp,
        site = InjectionSite.ABDOMEN_LEFT,
        dosageGiven = "40mg",
    )

    @Test
    fun `two interleaved medications never borrow another medication's log`() {
        // The first medication in the list is A, but the newest log overall belongs to B.
        val a = medication(1L, "A", plusDays(base, -30))
        val b = medication(2L, "B", plusDays(base, -1))
        val logs = listOf(
            log(1L, 2L, plusDays(base, -2)),
            log(2L, 1L, plusDays(base, -20)),
        )

        assertEquals(2L, NextDoseResolver.lastLogFor(1L, logs)?.id)
        assertEquals(1L, NextDoseResolver.lastLogFor(2L, logs)?.id)

        val nextA = NextDoseResolver.forMedication(a, logs)
        assertEquals(2L, nextA.lastLog?.id)
        assertEquals(plusDays(base, -20), nextA.lastInjectionAt)
        assertEquals(plusDays(base, -13), nextA.nextDoseTime)

        val nextB = NextDoseResolver.forMedication(b, logs)
        assertEquals(1L, nextB.lastLog?.id)
        assertEquals(plusDays(base, 5), nextB.nextDoseTime)

        assertEquals(a, NextDoseResolver.soonest(listOf(a, b), logs)?.medication)
    }

    @Test
    fun `without logs the medication creation date is the explicit fallback`() {
        val med = medication(7L, "Enbrel", plusDays(base, -10))
        val next = NextDoseResolver.forMedication(med, listOf(log(9L, 99L, base)))
        assertEquals(null, next.lastLog)
        assertEquals(med.createdAt, next.lastInjectionAt)
        assertEquals(plusDays(base, -3), next.nextDoseTime)
        assertEquals(med, NextDoseResolver.soonest(listOf(med), emptyList())?.medication)
    }

    @Test
    fun `no medications means no next dose`() {
        assertEquals(null, NextDoseResolver.soonest(emptyList(), emptyList()))
    }
}
