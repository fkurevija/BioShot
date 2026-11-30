package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.feature.medication.MedicationDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Pins that v4 loading-dose columns are populated and actually reach ScheduleEngine. */
class LoadingDosePolicyTest {
    private val base = 1_700_000_000_000L

    private fun plusDays(timestamp: Long, days: Int) = Calendar.getInstance().apply {
        timeInMillis = timestamp
        add(Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    private fun log(medicationId: Long, timestamp: Long) = InjectionLogEntity(
        medicationId = medicationId,
        timestamp = timestamp,
        site = InjectionSite.ABDOMEN_LEFT,
        dosageGiven = "40mg",
    )

    private fun loadingMedication() = MedicationEntity(
        id = 5L,
        name = "Humira",
        dosage = "40mg",
        frequency = ScheduleType.WEEKLY,
        deviceType = DeviceType.PEN,
        createdAt = base,
        isInitialLoadingDose = true,
        loadingDoseAmount = "40mg",
        notes = InductionNotes.format(InductionPhase(true, "Weeks 0, 2, 4"), ""),
    )

    @Test
    fun `wizard induction text becomes loading intervals handed to the schedule engine`() {
        val medication = loadingMedication()
        assertEquals(listOf(14, 14), LoadingDosePolicy.intervalsFor(medication))

        val firstDose = plusDays(base, 14)
        val first = LoadingDosePolicy.nextDoseFor(medication, listOf(log(5L, firstDose)), firstDose)
        assertEquals(plusDays(base, 28), first.nextTimestamp)
        assertNull(first.nextLoadingDoseIndex)
        assertTrue(first.isMaintenance)

        // A standard weekly schedule would have produced +21; the loading protocol must win.
        val withoutLoading = medication.copy(isInitialLoadingDose = false)
        assertEquals(
            plusDays(firstDose, 7),
            LoadingDosePolicy.nextDoseFor(withoutLoading, listOf(log(5L, firstDose)), firstDose).nextTimestamp,
        )

        val secondDose = plusDays(base, 28)
        val second = LoadingDosePolicy.nextDoseFor(
            medication,
            listOf(log(5L, firstDose), log(5L, secondDose)),
            secondDose,
        )
        assertEquals(plusDays(base, 35), second.nextTimestamp)
        assertTrue(second.isMaintenance)
    }

    @Test
    fun `unparseable or disabled induction falls back to the standard interval`() {
        val medication = loadingMedication().copy(
            notes = InductionNotes.format(InductionPhase(true, "ask your doctor"), ""),
        )
        assertEquals(null, LoadingDosePolicy.intervalsFor(medication))
        assertEquals(
            plusDays(base, 7),
            LoadingDosePolicy.nextDoseFor(medication, emptyList(), base).nextTimestamp,
        )
        assertEquals(null, LoadingDosePolicy.intervalsFor(medication.copy(isInitialLoadingDose = false)))
    }

    @Test
    fun `wizard draft populates all v4 medication columns`() {
        val draft = MedicationDraft(
            name = "Humira",
            dosage = "40mg",
            frequency = ScheduleType.WEEKLY,
            customIntervalDays = 7,
            deviceType = DeviceType.PEN,
            notes = "Induction Phase: Weeks 0, 2, 4. Evening dose",
            isInitialLoadingDose = true,
            loadingIntervalsDays = listOf(14, 14),
            inventoryCount = 6,
            expirationDate = 123_456L,
        )
        val entity = draft.toEntity(id = 9L)
        assertEquals(9L, entity.id)
        assertTrue(entity.isInitialLoadingDose)
        assertEquals("40mg", entity.loadingDoseAmount)
        assertEquals(6, entity.inventoryCount)
        assertEquals(123_456L, entity.expirationDate)
        assertEquals("Induction Phase: Weeks 0, 2, 4. Evening dose", entity.notes)
    }
}
