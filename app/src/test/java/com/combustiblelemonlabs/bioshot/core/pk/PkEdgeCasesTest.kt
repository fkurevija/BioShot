package com.combustiblelemonlabs.bioshot.core.pk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp
import kotlin.math.ln

/** Boundary cases for the one-compartment PK model and its curve generator. */
class PkEdgeCasesTest {

    private val hourMs = 60L * 60L * 1000L

    @Test
    fun `elimination rate constant is exact for non unit half lives`() {
        assertEquals(ln(2.0), PkCalculator.calculateEliminationRateConstant(1.0), 1e-12)
        assertEquals(2.0 * ln(2.0), PkCalculator.calculateEliminationRateConstant(0.5), 1e-12)
        assertEquals(ln(2.0) / 168.0, PkCalculator.calculateEliminationRateConstant(168.0), 1e-12)
        assertEquals(0.0, PkCalculator.calculateEliminationRateConstant(-0.5), 1e-12)
    }

    @Test
    fun `concentration is zero at the moment of dosing with invalid kinetics or zero bioavailability`() {
        val dose = PkCalculator.DoseEvent(timestamp = 100L, doseAmount = 40.0)
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(100L, dose, 24.0), 1e-12)
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(99L, dose, 24.0), 1e-12)

        val at24h = 100L + 24L * hourMs
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(at24h, dose, 0.0), 1e-12)
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(at24h, dose, -1.0), 1e-12)
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(at24h, dose, 24.0, 0.0), 1e-12)
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(at24h, dose, 24.0, -2.0), 1e-12)
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(at24h, dose, 24.0, 24.0, 0.0), 1e-12)
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(at24h, dose, 24.0, 24.0, -1.0), 1e-12)

        val inactive = dose.copy(bioavailability = 0.0)
        assertEquals(0.0, PkCalculator.calculateConcentrationAtTime(at24h, inactive, 24.0), 1e-12)
    }

    @Test
    fun `equal absorption and elimination half lives use the bateman limit exactly`() {
        val dose = PkCalculator.DoseEvent(timestamp = 0L, doseAmount = 40.0, bioavailability = 0.8)
        val dtHours = 12.0
        val ka = ln(2.0) / 24.0
        val expected = (0.8 * 40.0 * ka) * dtHours * exp(-ka * dtHours)

        val actual = PkCalculator.calculateConcentrationAtTime(
            timeMs = (dtHours * hourMs).toLong(),
            dose = dose,
            halfLifeHours = 24.0,
            absorptionHalfLifeHours = 24.0,
            volumeOfDistribution = 1.0,
        )
        assertEquals(expected, actual, 1e-9)
        assertTrue(actual > 0.0)
    }

    @Test
    fun `bioavailability and volume of distribution scale the concentration proportionally`() {
        val dose = PkCalculator.DoseEvent(timestamp = 0L, doseAmount = 100.0)
        val t = 10L * hourMs
        val full = PkCalculator.calculateConcentrationAtTime(t, dose, 12.0, 6.0)
        val halfBio = PkCalculator.calculateConcentrationAtTime(t, dose.copy(bioavailability = 0.5), 12.0, 6.0)
        val doubledVolume = PkCalculator.calculateConcentrationAtTime(t, dose, 12.0, 6.0, 2.0)

        assertEquals(full / 2.0, halfBio, 1e-9)
        assertEquals(full / 2.0, doubledVolume, 1e-9)
        assertTrue(full > 0.0)
    }

    @Test
    fun `curve generator rejects empty reversed or zero step ranges`() {
        val dose = PkCalculator.DoseEvent(timestamp = 0L, doseAmount = 40.0)
        assertTrue(
            PkCalculator.generateCurve(listOf(dose), 0L, 10L, stepCount = 0, halfLifeHours = 24.0).isEmpty(),
        )
        assertTrue(
            PkCalculator.generateCurve(listOf(dose), 0L, 10L, stepCount = -3, halfLifeHours = 24.0).isEmpty(),
        )
        assertTrue(
            PkCalculator.generateCurve(listOf(dose), 10L, 10L, stepCount = 5, halfLifeHours = 24.0).isEmpty(),
        )
        assertTrue(
            PkCalculator.generateCurve(listOf(dose), 100L, 10L, stepCount = 5, halfLifeHours = 24.0).isEmpty(),
        )
    }

    @Test
    fun `curve timestamps are evenly spaced and doses superpose`() {
        val dose = PkCalculator.DoseEvent(timestamp = 0L, doseAmount = 40.0)
        val start = 2L * hourMs
        val end = 6L * hourMs
        val single = PkCalculator.generateCurve(listOf(dose), start, end, 4, 24.0)
        val double = PkCalculator.generateCurve(listOf(dose, dose), start, end, 4, 24.0)

        assertEquals(5, single.size)
        assertEquals(listOf(start, 3L * hourMs, 4L * hourMs, 5L * hourMs, end), single.map { it.timestamp })
        assertEquals(single.size, double.size)
        double.forEachIndexed { index, point ->
            assertEquals(single[index].timestamp, point.timestamp)
            assertEquals(single[index].concentration * 2.0, point.concentration, 1e-9)
        }
        assertTrue(single.first().concentration > 0.0)
    }

    @Test
    fun `pk value objects expose their fields and the disclaimer is present`() {
        val dose = PkCalculator.DoseEvent(timestamp = 5L, doseAmount = 12.5, bioavailability = 0.75)
        val (timestamp, amount, bioavailability) = dose
        assertEquals(5L, timestamp)
        assertEquals(12.5, amount, 1e-9)
        assertEquals(0.75, bioavailability, 1e-9)
        assertEquals(dose, dose.copy(doseAmount = 1.0).copy(doseAmount = 12.5))

        val point = PkCalculator.PkDataPoint(timestamp = 7L, concentration = 3.25)
        val (pointTime, concentration) = point
        assertEquals(7L, pointTime)
        assertEquals(3.25, concentration, 1e-9)
        assertEquals(point, point.copy())
        assertTrue(point.concentration != 0.0)

        assertEquals(true, PkCalculator.DISCLAIMER_TEXT.startsWith("ESTIMATE ONLY"))
        assertTrue(PkCalculator.DISCLAIMER_TEXT.contains("medical advice"))
    }
}
