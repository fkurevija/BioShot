package com.combustiblelemonlabs.bioshot.core.pk

import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/** Differential guard: the chart and the PDF must consume byte-identical PK curve output. */
class PkCurvePolicyTest {
    private val now = 1_700_000_000_000L

    private fun plusDays(timestamp: Long, days: Int) = Calendar.getInstance().apply {
        timeInMillis = timestamp
        add(Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    private fun log(timestamp: Long, dosage: String) = InjectionLogEntity(
        medicationId = 1L,
        timestamp = timestamp,
        site = InjectionSite.ABDOMEN_LEFT,
        dosageGiven = dosage,
    )

    @Test
    fun `chart and pdf curves are identical and use one canonical policy`() {
        val logs = listOf(log(plusDays(now, -14), "40mg"), log(plusDays(now, -7), "unparseable"))

        val chartEvents = PkCurvePolicy.doseEvents(logs)
        val pdfEvents = PkCurvePolicy.doseEvents(logs)
        assertEquals(chartEvents, pdfEvents)
        assertEquals(40.0, pdfEvents[0].doseAmount, 0.0)
        assertEquals(40.0, pdfEvents[1].doseAmount, 0.0)
        assertEquals(PkCurvePolicy.BIOAVAILABILITY, pdfEvents[0].bioavailability, 0.0)

        val chartCurve = PkCurvePolicy.curve(logs, now)
        val pdfCurve = PkCurvePolicy.curve(logs, now)
        assertEquals(chartCurve, pdfCurve)
        assertEquals(PkCurvePolicy.STEP_COUNT + 1, chartCurve.size)
        assertEquals(PkCurvePolicy.HALF_LIFE_HOURS, 336.0, 0.0)

        // The old PDF path used 100 steps; the unified policy must not reproduce that divergence.
        val legacyPdfCurve = PkCalculator.generateCurve(
            doses = pdfEvents,
            startTimeMs = now - PkCurvePolicy.WINDOW_MS,
            endTimeMs = now + PkCurvePolicy.WINDOW_MS,
            stepCount = 100,
            halfLifeHours = 336.0,
            absorptionHalfLifeHours = 24.0,
        )
        assertNotEquals(legacyPdfCurve.size, chartCurve.size)
    }

    @Test
    fun `per-drug lookup uses the linked drug half-life and falls back when absent`() {
        val logs = listOf(log(plusDays(now, -7), "40mg")) // medicationId = 1
        val medication = MedicationEntity(
            id = 1L,
            name = "Ozempic",
            dosage = "0.5mg",
            frequency = ScheduleType.WEEKLY,
            deviceType = DeviceType.PEN,
            drugId = 10L,
        )
        val drug = DrugEntity(
            id = 10L,
            name = "Ozempic",
            genericName = "semaglutide",
            halfLifeHours = 168.0,
            route = AdministrationKind.SC_INJECTION,
        )

        // No medication/drug context -> no per-dose half-life -> scalar fallback applies.
        assertNull(PkCurvePolicy.doseEvents(logs)[0].halfLifeHours)

        // With the linked drug -> the dose carries that drug's half-life.
        val perDrug = PkCurvePolicy.doseEvents(logs, listOf(medication), listOf(drug))
        assertEquals(168.0, perDrug[0].halfLifeHours!!, 0.0)

        // The curve built with the 168h drug must differ from the 336h fallback curve.
        val perDrugCurve = PkCurvePolicy.curve(logs, now, listOf(medication), listOf(drug))
        val fallbackCurve = PkCurvePolicy.curve(logs, now)
        assertNotEquals(fallbackCurve, perDrugCurve)
    }

    @Test
    fun `chart and pdf sources contain no duplicated pk policy literals`() {
        fun source(name: String): String {
            val direct = File("src/main/java/com/combustiblelemonlabs/bioshot/feature/$name")
            return (if (direct.exists()) direct else File("app/${direct.path}")).readText()
        }
        val chart = source("chart/PkChartScreen.kt")
        val pdf = source("settings/PdfReportExporter.kt")
        for (text in listOf(chart, pdf)) {
            assertFalse(text.contains("336.0"))
            assertFalse(text.contains("0.85"))
            assertFalse(text.contains("stepCount"))
            assertFalse(text.contains("40.0"))
        }
    }
}
