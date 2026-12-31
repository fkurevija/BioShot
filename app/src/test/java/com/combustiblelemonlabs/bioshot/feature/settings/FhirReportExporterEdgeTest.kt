package com.combustiblelemonlabs.bioshot.feature.settings

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.SymptomEntryEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Branch coverage for the pure FHIR JSON builder: optional notes, lot numbers and formatting. */
class FhirReportExporterEdgeTest {

    private fun resources(jsonString: String) =
        Json.parseToJsonElement(jsonString).jsonObject["entry"]!!.jsonArray.map {
            it.jsonObject["resource"]!!.jsonObject
        }

    @Test
    fun `medication dosage text carries the schedule and device names`() {
        val medication = MedicationEntity(
            id = 2L,
            name = "Enbrel",
            dosage = "50mg",
            frequency = ScheduleType.CUSTOM,
            customIntervalDays = 14,
            deviceType = DeviceType.AUTO_INJECTOR,
        )
        val resource = resources(
            FhirReportExporter.buildFhirJsonString(listOf(medication), emptyList(), emptyList()),
        ).single()

        assertEquals("MedicationStatement", resource["resourceType"]?.jsonPrimitive?.content)
        assertEquals("med-2", resource["id"]?.jsonPrimitive?.content)
        assertEquals("active", resource["status"]?.jsonPrimitive?.content)
        assertEquals("Enbrel", resource["medicationCodeableConcept"]?.jsonObject?.get("text")?.jsonPrimitive?.content)
        assertEquals(
            "50mg (CUSTOM, AUTO_INJECTOR)",
            resource["dosage"]?.jsonArray?.get(0)?.jsonObject?.get("text")?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `injection note is omitted for null and blank lot numbers`() {
        listOf(null, "   ").forEach { lot ->
            val log = InjectionLogEntity(
                id = 3L,
                medicationId = 2L,
                timestamp = 0L,
                site = InjectionSite.ARM_LEFT,
                dosageGiven = "50mg",
                lotNumber = lot,
                painLevel = 7,
            )
            val resource = resources(
                FhirReportExporter.buildFhirJsonString(emptyList(), listOf(log), emptyList()),
            ).single()
            assertFalse("lot=$lot", resource.containsKey("note"))
            assertEquals("ARM_LEFT", resource["site"]?.jsonObject?.get("text")?.jsonPrimitive?.content)
            assertEquals("1970-01-01T00:00:00Z", resource["effectiveDateTime"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun `injection note omits the pain segment when no pain level was recorded`() {
        // IV infusions (and any log stored without pain) must never be exported with a
        // fabricated 0/10 — provider-facing output may only contain recorded values.
        val log = InjectionLogEntity(
            id = 4L,
            medicationId = 2L,
            timestamp = 1_700_000_000_000L,
            site = InjectionSite.THIGH_LEFT,
            dosageGiven = "40mg",
            lotNumber = "LOT-77",
        )
        val resource = resources(
            FhirReportExporter.buildFhirJsonString(emptyList(), listOf(log), emptyList()),
        ).single()

        assertEquals("completed", resource["status"]?.jsonPrimitive?.content)
        assertEquals("40mg", resource["dosage"]?.jsonObject?.get("text")?.jsonPrimitive?.content)
        assertEquals(
            "Lot: LOT-77",
            resource["note"]?.jsonArray?.get(0)?.jsonObject?.get("text")?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `injection note carries a recorded pain level`() {
        val log = InjectionLogEntity(
            id = 4L,
            medicationId = 2L,
            timestamp = 1_700_000_000_000L,
            site = InjectionSite.THIGH_LEFT,
            dosageGiven = "40mg",
            lotNumber = "LOT-77",
            painLevel = 7,
        )
        val resource = resources(
            FhirReportExporter.buildFhirJsonString(emptyList(), listOf(log), emptyList()),
        ).single()

        assertEquals(
            "Lot: LOT-77, Pain: 7/10",
            resource["note"]?.jsonArray?.get(0)?.jsonObject?.get("text")?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `symptom note is optional and severity is emitted as an integer`() {
        listOf(null, " ").forEach { notes ->
            val symptom = SymptomEntryEntity(
                id = 5L,
                timestamp = 0L,
                severity = 9,
                symptomName = "Rash",
                notes = notes,
            )
            val resource = resources(
                FhirReportExporter.buildFhirJsonString(emptyList(), emptyList(), listOf(symptom)),
            ).single()
            assertFalse("notes=$notes", resource.containsKey("note"))
            assertEquals("final", resource["status"]?.jsonPrimitive?.content)
            assertEquals("Rash", resource["code"]?.jsonObject?.get("text")?.jsonPrimitive?.content)
            assertEquals(9, resource["valueInteger"]?.jsonPrimitive?.int)
        }

        val withNote = SymptomEntryEntity(id = 6L, timestamp = 0L, severity = 1, symptomName = "Pain", notes = "morning")
        val resource = resources(
            FhirReportExporter.buildFhirJsonString(emptyList(), emptyList(), listOf(withNote)),
        ).single()
        assertEquals("morning", resource["note"]?.jsonArray?.get(0)?.jsonObject?.get("text")?.jsonPrimitive?.content)
    }

    @Test
    fun `bundle groups resources in medication log symptom order and stamps the export time`() {
        val medication = MedicationEntity(id = 1L, name = "Humira", dosage = "40mg",
            frequency = ScheduleType.WEEKLY, deviceType = DeviceType.PEN)
        val log = InjectionLogEntity(id = 2L, medicationId = 1L, timestamp = 0L,
            site = InjectionSite.ABDOMEN_RIGHT, dosageGiven = "40mg")
        val symptom = SymptomEntryEntity(id = 3L, timestamp = 0L, severity = 3, symptomName = "Fatigue")

        val jsonString = FhirReportExporter.buildFhirJsonString(listOf(medication), listOf(log), listOf(symptom))
        val bundle = Json.parseToJsonElement(jsonString).jsonObject
        assertEquals("Bundle", bundle["resourceType"]?.jsonPrimitive?.content)
        assertEquals("collection", bundle["type"]?.jsonPrimitive?.content)
        assertNotNull(bundle["timestamp"]?.jsonPrimitive?.content)
        assertTrue(
            Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z""")
                .matches(bundle["timestamp"]?.jsonPrimitive?.content.orEmpty()),
        )
        assertEquals(
            listOf("med-1", "inj-2", "symptom-3"),
            resources(jsonString).map { it["id"]?.jsonPrimitive?.content },
        )
    }
}
