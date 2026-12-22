package com.combustiblelemonlabs.bioshot.core.database

import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure behaviour of the Room entity models: frequency formatting and field accessors. */
class EntitiesPureTest {

    private fun medication(
        frequency: ScheduleType,
        customIntervalDays: Int = 14,
    ) = MedicationEntity(
        id = 1L,
        name = "Humira",
        dosage = "40mg",
        frequency = frequency,
        customIntervalDays = customIntervalDays,
        deviceType = DeviceType.PEN,
    )

    @Test
    fun `standard schedule types have fixed human readable frequencies`() {
        assertEquals("Daily", medication(ScheduleType.DAILY).getFormattedFrequency())
        assertEquals("Weekly", medication(ScheduleType.WEEKLY).getFormattedFrequency())
        assertEquals("Every 2 Weeks", medication(ScheduleType.BIWEEKLY).getFormattedFrequency())
        assertEquals("Monthly", medication(ScheduleType.MONTHLY).getFormattedFrequency())
        assertEquals("As Needed", medication(ScheduleType.AS_NEEDED).getFormattedFrequency())
    }

    @Test
    fun `custom frequency prefers months then weeks then days with correct plurality`() {
        assertEquals("Every 1 Month", medication(ScheduleType.CUSTOM, 30).getFormattedFrequency())
        assertEquals("Every 2 Months", medication(ScheduleType.CUSTOM, 60).getFormattedFrequency())
        assertEquals("Every 3 Months", medication(ScheduleType.CUSTOM, 90).getFormattedFrequency())
        assertEquals("Every 1 Week", medication(ScheduleType.CUSTOM, 7).getFormattedFrequency())
        assertEquals("Every 2 Weeks", medication(ScheduleType.CUSTOM, 14).getFormattedFrequency())
        assertEquals("Every 12 Weeks", medication(ScheduleType.CUSTOM, 84).getFormattedFrequency())
        assertEquals("Every 1 Day", medication(ScheduleType.CUSTOM, 1).getFormattedFrequency())
        assertEquals("Every 3 Days", medication(ScheduleType.CUSTOM, 3).getFormattedFrequency())
        assertEquals("Every 10 Days", medication(ScheduleType.CUSTOM, 10).getFormattedFrequency())
    }

    @Test
    fun `custom frequency coerces zero and negative day counts to one day`() {
        assertEquals("Every 1 Day", medication(ScheduleType.CUSTOM, 0).getFormattedFrequency())
        assertEquals("Every 1 Day", medication(ScheduleType.CUSTOM, -30).getFormattedFrequency())
        assertEquals("Every 1 Day", medication(ScheduleType.CUSTOM, -7).getFormattedFrequency())
    }

    @Test
    fun `medication entity exposes every persisted column`() {
        val entity = MedicationEntity(
            id = 4L,
            name = "Stelara",
            dosage = "45mg",
            frequency = ScheduleType.CUSTOM,
            customIntervalDays = 84,
            deviceType = DeviceType.SYRINGE,
            notes = "loading phase",
            createdAt = 123L,
            isInitialLoadingDose = true,
            loadingDoseAmount = "90mg",
            inventoryCount = 3,
            expirationDate = 999L,
        )
        assertEquals(4L, entity.id)
        assertEquals("Stelara", entity.name)
        assertEquals("45mg", entity.dosage)
        assertEquals(ScheduleType.CUSTOM, entity.frequency)
        assertEquals(84, entity.customIntervalDays)
        assertEquals(DeviceType.SYRINGE, entity.deviceType)
        assertEquals("loading phase", entity.notes)
        assertEquals(123L, entity.createdAt)
        assertEquals(true, entity.isInitialLoadingDose)
        assertEquals("90mg", entity.loadingDoseAmount)
        assertEquals(3, entity.inventoryCount)
        assertEquals(999L, entity.expirationDate)
        assertEquals(entity, entity.copy())
        assertEquals(0, entity.copy(inventoryCount = 0).inventoryCount)
        assertNotEquals(entity, entity.copy(isInitialLoadingDose = false))
    }

    @Test
    fun `injection log entity exposes every persisted column`() {
        val entity = InjectionLogEntity(
            id = 9L,
            medicationId = 4L,
            timestamp = 555L,
            site = InjectionSite.BUTTOCK_LEFT,
            dosageGiven = "45mg",
            lotNumber = "LOT-A",
            notes = "no reaction",
            painLevel = 0,
            sideEffects = listOf("headache"),
        )
        assertEquals(9L, entity.id)
        assertEquals(4L, entity.medicationId)
        assertEquals(555L, entity.timestamp)
        assertEquals(InjectionSite.BUTTOCK_LEFT, entity.site)
        assertEquals("45mg", entity.dosageGiven)
        assertEquals("LOT-A", entity.lotNumber)
        assertEquals("no reaction", entity.notes)
        assertEquals(0, entity.painLevel)
        assertEquals(listOf("headache"), entity.sideEffects)
        assertEquals(entity, entity.copy())
        assertNull(entity.copy(lotNumber = null).lotNumber)
    }

    @Test
    fun `symptom entity exposes every persisted column`() {
        val entity = SymptomEntryEntity(
            id = 12L,
            timestamp = 700L,
            severity = 8,
            symptomName = "Fatigue",
            notes = "all day",
            tags = listOf("Fatigue", "Brain fog"),
        )
        assertEquals(12L, entity.id)
        assertEquals(700L, entity.timestamp)
        assertEquals(8, entity.severity)
        assertEquals("Fatigue", entity.symptomName)
        assertEquals("all day", entity.notes)
        assertEquals(listOf("Fatigue", "Brain fog"), entity.tags)
        assertEquals(entity, entity.copy())
        assertEquals(1, entity.copy(severity = 1).severity)
    }

    @Test
    fun `weight log entity defaults to pounds and keeps optional body metrics nullable`() {
        val defaultEntity = WeightLogEntity(timestamp = 800L, weight = 180.5)
        assertEquals(0L, defaultEntity.id)
        assertEquals(800L, defaultEntity.timestamp)
        assertEquals(180.5, defaultEntity.weight, 1e-9)
        assertEquals("lbs", defaultEntity.unit)
        assertNull(defaultEntity.bodyFatPercentage)
        assertNull(defaultEntity.waistCm)
        assertNull(defaultEntity.notes)

        val entity = WeightLogEntity(
            id = 3L,
            timestamp = 801L,
            weight = 81.2,
            unit = "kg",
            bodyFatPercentage = 22.5,
            waistCm = 91.0,
            notes = "morning weigh-in",
        )
        assertEquals(3L, entity.id)
        assertEquals(801L, entity.timestamp)
        assertEquals(81.2, entity.weight, 1e-9)
        assertEquals("kg", entity.unit)
        assertEquals(22.5, entity.bodyFatPercentage!!, 1e-9)
        assertEquals(91.0, entity.waistCm!!, 1e-9)
        assertEquals("morning weigh-in", entity.notes)
        assertEquals(entity, entity.copy())
        assertNull(entity.copy(bodyFatPercentage = null).bodyFatPercentage)
    }
}
