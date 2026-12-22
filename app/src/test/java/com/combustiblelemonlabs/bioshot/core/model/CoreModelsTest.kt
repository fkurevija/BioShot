package com.combustiblelemonlabs.bioshot.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic tests for the serializable domain enums and data models. */
class CoreModelsTest {

    @Test
    fun `injection site enum has all eight body sites and round trips by name`() {
        assertEquals(
            listOf(
                "ABDOMEN_LEFT", "ABDOMEN_RIGHT",
                "THIGH_LEFT", "THIGH_RIGHT",
                "ARM_LEFT", "ARM_RIGHT",
                "BUTTOCK_LEFT", "BUTTOCK_RIGHT", "UNKNOWN",
            ),
            InjectionSite.entries.map { it.name },
        )
        InjectionSite.entries.forEach { site ->
            assertEquals(site, InjectionSite.valueOf(site.name))
        }
        assertEquals(4, InjectionSite.entries.count { it.name.endsWith("_LEFT") })
        assertEquals(4, InjectionSite.entries.count { it.name.endsWith("_RIGHT") })
    }

    @Test
    fun `device type and schedule type enums expose the supported variants`() {
        assertEquals(listOf("AUTO_INJECTOR", "PEN", "SYRINGE", "PUMP", "UNKNOWN"), DeviceType.entries.map { it.name })
        assertEquals(
            listOf("WEEKLY", "BIWEEKLY", "MONTHLY", "DAILY", "AS_NEEDED", "CUSTOM", "UNKNOWN"),
            ScheduleType.entries.map { it.name },
        )
        DeviceType.entries.forEach { assertEquals(it, DeviceType.valueOf(it.name)) }
        ScheduleType.entries.forEach { assertEquals(it, ScheduleType.valueOf(it.name)) }
        assertEquals(2, ScheduleType.entries.count { it.name.contains("EEKLY") })
    }

    @Test
    fun `medication defaults leave id and notes unset and stamp creation time`() {
        val medication = Medication(
            name = "Humira",
            dosage = "40mg",
            frequency = ScheduleType.BIWEEKLY,
            deviceType = DeviceType.PEN,
        )

        assertEquals(0L, medication.id)
        assertEquals("Humira", medication.name)
        assertEquals("40mg", medication.dosage)
        assertEquals(ScheduleType.BIWEEKLY, medication.frequency)
        assertEquals(DeviceType.PEN, medication.deviceType)
        assertNull(medication.notes)
        assertTrue(medication.createdAt > 1_000_000_000_000L)
    }

    @Test
    fun `medication explicit values survive construction copying and destructuring`() {
        val original = Medication(
            id = 7L,
            name = "Enbrel",
            dosage = "50mg",
            frequency = ScheduleType.WEEKLY,
            deviceType = DeviceType.AUTO_INJECTOR,
            notes = "rotate sites",
            createdAt = 1_700_000_000_000L,
        )

        assertEquals(7L, original.id)
        assertEquals("rotate sites", original.notes)
        assertEquals(1_700_000_000_000L, original.createdAt)
        assertEquals(7L, original.id)
        assertEquals("Enbrel", original.name)
        assertEquals("50mg", original.dosage)
        assertEquals(ScheduleType.WEEKLY, original.frequency)
        assertEquals(DeviceType.AUTO_INJECTOR, original.deviceType)
        assertEquals("rotate sites", original.notes)
        assertEquals(1_700_000_000_000L, original.createdAt)

        val edited = original.copy(dosage = "25mg")
        assertEquals("25mg", edited.dosage)
        assertEquals(original.name, edited.name)
        assertEquals(original.id, edited.id)
        assertNotEquals(original, edited)
        assertEquals(original, original.copy())
        assertFalse(original == Medication(id = 8L, name = original.name, dosage = original.dosage,
            frequency = original.frequency, deviceType = original.deviceType, notes = original.notes,
            createdAt = original.createdAt))
    }

    @Test
    fun `injection log defaults and explicit fields are preserved`() {
        val defaultLog = InjectionLog(
            medicationId = 3L,
            site = InjectionSite.ABDOMEN_LEFT,
            dosageGiven = "40mg",
        )
        assertEquals(0L, defaultLog.id)
        assertEquals(3L, defaultLog.medicationId)
        assertNull(defaultLog.lotNumber)
        assertNull(defaultLog.notes)
        assertNull(defaultLog.painLevel)
        assertTrue(defaultLog.sideEffects.isEmpty())
        assertTrue(defaultLog.timestamp > 1_000_000_000_000L)

        val log = InjectionLog(
            id = 11L,
            medicationId = 3L,
            timestamp = 42L,
            site = InjectionSite.THIGH_RIGHT,
            dosageGiven = "50mg",
            lotNumber = "LOT-9",
            notes = "mild bruising",
            painLevel = 4,
            sideEffects = listOf("nausea", "fatigue"),
        )
        assertEquals(11L, log.id)
        assertEquals(3L, log.medicationId)
        assertEquals(42L, log.timestamp)
        assertEquals(InjectionSite.THIGH_RIGHT, log.site)
        assertEquals("50mg", log.dosageGiven)
        assertEquals("LOT-9", log.lotNumber)
        assertEquals("mild bruising", log.notes)
        assertEquals(4, log.painLevel)
        assertEquals(listOf("nausea", "fatigue"), log.sideEffects)
        assertEquals(log, log.copy())
        assertEquals(listOf("nausea"), log.copy(sideEffects = listOf("nausea")).sideEffects)
        assertNotEquals(log, log.copy(painLevel = 5))
    }

    @Test
    fun `symptom entry defaults and explicit fields are preserved`() {
        val defaultEntry = SymptomEntry(severity = 5, symptomName = "Joint pain")
        assertEquals(0L, defaultEntry.id)
        assertEquals(5, defaultEntry.severity)
        assertEquals("Joint pain", defaultEntry.symptomName)
        assertNull(defaultEntry.notes)
        assertTrue(defaultEntry.tags.isEmpty())
        assertTrue(defaultEntry.timestamp > 1_000_000_000_000L)

        val entry = SymptomEntry(
            id = 21L,
            timestamp = 100L,
            severity = 10,
            symptomName = "Flare",
            notes = "worst day",
            tags = listOf("Pain", "Stiffness"),
        )
        assertEquals(21L, entry.id)
        assertEquals(100L, entry.timestamp)
        assertEquals(10, entry.severity)
        assertEquals("Flare", entry.symptomName)
        assertEquals("worst day", entry.notes)
        assertEquals(listOf("Pain", "Stiffness"), entry.tags)
        assertEquals(entry, entry.copy())
        assertEquals(1, entry.copy(severity = 1, tags = emptyList()).severity)
    }

    @Test
    fun `drug optional identifiers default to null and round trip with explicit values`() {
        val simple = Drug(name = "Adalimumab")
        assertEquals(0L, simple.id)
        assertEquals("Adalimumab", simple.name)
        assertNull(simple.genericName)
        assertNull(simple.manufacturer)
        assertNull(simple.ndcCode)
        assertTrue(simple.createdAt > 1_000_000_000_000L)

        val drug = Drug(
            id = 5L,
            name = "Humira",
            genericName = "Adalimumab",
            manufacturer = "AbbVie",
            ndcCode = "0074-3402",
            createdAt = 77L,
        )
        assertEquals(5L, drug.id)
        assertEquals("Humira", drug.name)
        assertEquals("Adalimumab", drug.genericName)
        assertEquals("AbbVie", drug.manufacturer)
        assertEquals("0074-3402", drug.ndcCode)
        assertEquals(77L, drug.createdAt)
        assertEquals(drug, drug.copy())
        assertEquals("Humira", drug.copy(manufacturer = null).name)
        assertNotEquals(simple, drug)
    }
}
