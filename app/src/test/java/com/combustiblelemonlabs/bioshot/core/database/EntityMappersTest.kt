package com.combustiblelemonlabs.bioshot.core.database

import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class EntityMappersTest {

    private val medicationEntity = MedicationEntity(
        id = 3L,
        name = "Humira",
        dosage = "40mg",
        frequency = ScheduleType.BIWEEKLY,
        deviceType = DeviceType.PEN,
        notes = "pre-filled pen",
        createdAt = 1_700_000_000_000L,
        isInitialLoadingDose = true,
        loadingDoseAmount = "80mg",
        inventoryCount = 2,
        expirationDate = 1_750_000_000_000L,
        drugId = 7L,
    )

    @Test
    fun `medication entity to domain maps every shared field including drugId`() {
        val domain = medicationEntity.toDomain()
        assertEquals(3L, domain.id)
        assertEquals("Humira", domain.name)
        assertEquals("40mg", domain.dosage)
        assertEquals(ScheduleType.BIWEEKLY, domain.frequency)
        assertEquals(DeviceType.PEN, domain.deviceType)
        assertEquals("pre-filled pen", domain.notes)
        assertEquals(1_700_000_000_000L, domain.createdAt)
        assertEquals(7L, domain.drugId)
    }

    @Test
    fun `medication domain to entity maps drugId and defaults entity-only columns`() {
        val domain = medicationEntity.toDomain()
        val entity = domain.toEntity()
        assertEquals(3L, entity.id)
        assertEquals("Humira", entity.name)
        assertEquals("40mg", entity.dosage)
        assertEquals(ScheduleType.BIWEEKLY, entity.frequency)
        assertEquals(DeviceType.PEN, entity.deviceType)
        assertEquals("pre-filled pen", entity.notes)
        assertEquals(1_700_000_000_000L, entity.createdAt)
        assertEquals(7L, entity.drugId)
        assertEquals(14, entity.customIntervalDays)
        assertFalse(entity.isInitialLoadingDose)
        assertNull(entity.loadingDoseAmount)
        assertEquals(0, entity.inventoryCount)
        assertNull(entity.expirationDate)
    }

    @Test
    fun `medication round trip preserves mapped fields`() {
        val back = medicationEntity.toDomain().toEntity()
        assertEquals(medicationEntity.id, back.id)
        assertEquals(medicationEntity.name, back.name)
        assertEquals(medicationEntity.dosage, back.dosage)
        assertEquals(medicationEntity.deviceType, back.deviceType)
        assertEquals(medicationEntity.drugId, back.drugId)
    }

    @Test
    fun `medication without drugId maps to null both directions`() {
        val entity = MedicationEntity(
            id = 1L,
            name = "X",
            dosage = "1mg",
            frequency = ScheduleType.DAILY,
            deviceType = DeviceType.SYRINGE,
        )
        assertNull(entity.drugId)
        assertNull(entity.toDomain().drugId)
        assertNull(entity.toDomain().toEntity().drugId)
    }

    private val drugEntity = DrugEntity(
        id = 11L,
        name = "Humira",
        genericName = "Adalimumab",
        manufacturer = "AbbVie",
        ndcCode = "0074-3402",
        createdAt = 42L,
    )

    @Test
    fun `drug entity round trip preserves every field`() {
        assertEquals(drugEntity, drugEntity.toDomain().toEntity())
        val domain = drugEntity.toDomain()
        assertEquals(11L, domain.id)
        assertEquals("Humira", domain.name)
        assertEquals("Adalimumab", domain.genericName)
        assertEquals("AbbVie", domain.manufacturer)
        assertEquals("0074-3402", domain.ndcCode)
        assertEquals(42L, domain.createdAt)
    }

    @Test
    fun `drug domain round trip preserves every field`() {
        val domain = drugEntity.toDomain()
        assertEquals(domain, domain.toEntity().toDomain())
    }

    @Test
    fun `drug without optional identifiers maps to null`() {
        val entity = DrugEntity(id = 1L, name = "Adalimumab")
        assertNull(entity.genericName)
        assertNull(entity.manufacturer)
        assertNull(entity.ndcCode)
        assertNull(entity.toDomain().genericName)
        assertNull(entity.toDomain().manufacturer)
        assertNull(entity.toDomain().ndcCode)
    }
}
