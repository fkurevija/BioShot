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
        val (id, name, dosage, frequency, days, device, notes, created, loading, amount, inventory, expiry) = entity
        assertEquals(4L, id)
        assertEquals("Stelara", name)
        assertEquals("45mg", dosage)
        assertEquals(ScheduleType.CUSTOM, frequency)
        assertEquals(84, days)
        assertEquals(DeviceType.SYRINGE, device)
        assertEquals("loading phase", notes)
        assertEquals(123L, created)
        assertEquals(true, loading)
        assertEquals("90mg", amount)
        assertEquals(3, inventory)
        assertEquals(999L, expiry)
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
        val (id, medicationId, timestamp, site, dosage, lot, notes, pain, effects) = entity
        assertEquals(9L, id)
        assertEquals(4L, medicationId)
        assertEquals(555L, timestamp)
        assertEquals(InjectionSite.BUTTOCK_LEFT, site)
        assertEquals("45mg", dosage)
        assertEquals("LOT-A", lot)
        assertEquals("no reaction", notes)
        assertEquals(0, pain)
        assertEquals(listOf("headache"), effects)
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
        val (id, timestamp, severity, name, notes, tags) = entity
        assertEquals(12L, id)
        assertEquals(700L, timestamp)
        assertEquals(8, severity)
        assertEquals("Fatigue", name)
        assertEquals("all day", notes)
        assertEquals(listOf("Fatigue", "Brain fog"), tags)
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
        val (id, timestamp, weight, unit, bodyFat, waist, notes) = entity
        assertEquals(3L, id)
        assertEquals(801L, timestamp)
        assertEquals(81.2, weight, 1e-9)
        assertEquals("kg", unit)
        assertEquals(22.5, bodyFat!!, 1e-9)
        assertEquals(91.0, waist!!, 1e-9)
        assertEquals("morning weigh-in", notes)
        assertEquals(entity, entity.copy())
        assertNull(entity.copy(bodyFatPercentage = null).bodyFatPercentage)
    }
}
