package com.combustiblelemonlabs.bioshot.core

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.SymptomEntryEntity
import com.combustiblelemonlabs.bioshot.core.database.WeightLogEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionLog
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.pk.PkCalculator
import com.combustiblelemonlabs.bioshot.core.schedule.DoseSchedule
import com.combustiblelemonlabs.bioshot.core.usecase.ImportBackupUseCase
import com.combustiblelemonlabs.bioshot.core.usecase.BackupConflictStrategy
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduleRequest
import com.combustiblelemonlabs.bioshot.usecase.FakeBackupCoordinatorClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Remaining accessor and boundary branches in the pure JVM-testable core code. */
class PureGapsTest {

    @Test
    fun `entity and model property getters are readable directly`() {
        val medication = MedicationEntity(
            id = 1L, name = "Humira", dosage = "40mg", frequency = ScheduleType.CUSTOM,
            deviceType = DeviceType.SYRINGE, notes = "notes", isInitialLoadingDose = true,
            loadingDoseAmount = "80mg", inventoryCount = 2, expirationDate = 55L,
        )
        assertEquals(DeviceType.SYRINGE, medication.deviceType)
        assertEquals("notes", medication.notes)
        assertEquals(true, medication.isInitialLoadingDose)
        assertEquals("80mg", medication.loadingDoseAmount)
        assertEquals(55L, medication.expirationDate)

        val log = InjectionLogEntity(
            id = 2L, medicationId = 1L, timestamp = 3L, site = InjectionSite.THIGH_RIGHT,
            dosageGiven = "40mg", lotNumber = "L", notes = "n", painLevel = 1,
            sideEffects = listOf("ITCH"),
        )
        assertEquals(2L, log.id)
        assertEquals(InjectionSite.THIGH_RIGHT, log.site)
        assertEquals("40mg", log.dosageGiven)
        assertEquals("L", log.lotNumber)
        assertEquals("n", log.notes)
        assertEquals(1, log.painLevel)
        assertEquals(listOf("ITCH"), log.sideEffects)

        val symptom = SymptomEntryEntity(
            id = 4L, timestamp = 5L, severity = 6, symptomName = "Pain", notes = "n", tags = listOf("t"),
        )
        assertEquals(4L, symptom.id)
        assertEquals(5L, symptom.timestamp)
        assertEquals("Pain", symptom.symptomName)
        assertEquals("n", symptom.notes)
        assertEquals(listOf("t"), symptom.tags)

        val weight = WeightLogEntity(id = 7L, timestamp = 8L, weight = 9.0)
        assertEquals(7L, weight.id)
        assertEquals(8L, weight.timestamp)
        assertEquals(9.0, weight.weight, 1e-9)
        assertNull(weight.bodyFatPercentage)

        val injection = InjectionLog(medicationId = 1L, site = InjectionSite.ARM_RIGHT, dosageGiven = "50mg")
        assertEquals(InjectionSite.ARM_RIGHT, injection.site)
        assertEquals("50mg", injection.dosageGiven)

        val request = ReminderScheduleRequest(
            medicationId = 1L, nextDoseTimeMs = 2L, medicationName = "Humira", dosage = "40mg",
            reminders = listOf(CustomReminder(amount = 1, unit = com.combustiblelemonlabs.bioshot.core.notifications.ReminderUnit.DAYS)),
        )
        assertEquals("40mg", request.dosage)
    }

    @Test
    fun `millis until next dose works with the default system clock`() {
        val farFuture = System.currentTimeMillis() + 200L * 24L * 60L * 60L * 1000L
        assertTrue(DoseSchedule.millisUntilNextDose(farFuture, ScheduleType.WEEKLY, 7) > 0L)
    }

    @Test
    fun `backup validation rejects an object without tables`() = runTest {
        val client = FakeBackupCoordinatorClient()
        val result = ImportBackupUseCase(client)("""{"schemaVersion":4}""", BackupConflictStrategy.MERGE)
        assertTrue(result.isFailure)
        assertTrue(client.imports.isEmpty())
    }

    @Test
    fun `backup validation rejects a non object root`() = runTest {
        val client = FakeBackupCoordinatorClient()
        val result = ImportBackupUseCase(client)("[1,2,3]", BackupConflictStrategy.MERGE)
        assertTrue(result.isFailure)
        assertTrue(client.imports.isEmpty())
    }

    @Test
    fun `negative raw concentration from a negative dose is clamped to zero`() {
        val dose = PkCalculator.DoseEvent(timestamp = 0L, doseAmount = -50.0)
        val concentration = PkCalculator.calculateConcentrationAtTime(
            timeMs = 5L * 60L * 60L * 1000L,
            dose = dose,
            halfLifeHours = 168.0,
            absorptionHalfLifeHours = 24.0,
        )
        assertEquals(0.0, concentration, 1e-12)
    }
}
