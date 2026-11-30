package com.combustiblelemonlabs.bioshot.core.pk

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity

/** Single PK modeling policy consumed by both the on-screen chart and the doctor PDF report. */
object PkCurvePolicy {
    const val HALF_LIFE_HOURS = 336.0
    const val ABSORPTION_HALF_LIFE_HOURS = 24.0
    const val DEFAULT_DOSE_AMOUNT = 40.0
    const val BIOAVAILABILITY = 0.85
    const val STEP_COUNT = 120
    const val WINDOW_DAYS = 30L
    const val WINDOW_MS = WINDOW_DAYS * 24L * 60L * 60L * 1000L

    fun doseAmount(dosageGiven: String): Double =
        dosageGiven.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: DEFAULT_DOSE_AMOUNT

    fun doseEvents(logs: List<InjectionLogEntity>): List<PkCalculator.DoseEvent> =
        logs.map {
            PkCalculator.DoseEvent(
                timestamp = it.timestamp,
                doseAmount = doseAmount(it.dosageGiven),
                bioavailability = BIOAVAILABILITY,
            )
        }

    fun curve(
        logs: List<InjectionLogEntity>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<PkCalculator.PkDataPoint> = PkCalculator.generateCurve(
        doses = doseEvents(logs),
        startTimeMs = nowMs - WINDOW_MS,
        endTimeMs = nowMs + WINDOW_MS,
        stepCount = STEP_COUNT,
        halfLifeHours = HALF_LIFE_HOURS,
        absorptionHalfLifeHours = ABSORPTION_HALF_LIFE_HOURS,
    )
}
