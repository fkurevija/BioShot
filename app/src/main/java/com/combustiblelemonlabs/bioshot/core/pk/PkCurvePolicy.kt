package com.combustiblelemonlabs.bioshot.core.pk

import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity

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

    fun doseEvents(
        logs: List<InjectionLogEntity>,
        medications: List<MedicationEntity> = emptyList(),
        drugs: List<DrugEntity> = emptyList(),
    ): List<PkCalculator.DoseEvent> {
        val drugByMedicationId = resolveDrugsByMedication(medications, drugs)
        return logs.map { log ->
            val drug = drugByMedicationId[log.medicationId]
            PkCalculator.DoseEvent(
                timestamp = log.timestamp,
                doseAmount = doseAmount(log.dosageGiven),
                bioavailability = drug?.bioavailability ?: BIOAVAILABILITY,
                // null when the medication has no linked drug (or the drug has no half-life);
                // PkCalculator.generateCurve then falls back to HALF_LIFE_HOURS.
                halfLifeHours = drug?.halfLifeHours,
            )
        }
    }

    /** Maps each medication id to its linked drug's PK record when both sides are present. */
    private fun resolveDrugsByMedication(
        medications: List<MedicationEntity>,
        drugs: List<DrugEntity>,
    ): Map<Long, DrugEntity> {
        if (medications.isEmpty() || drugs.isEmpty()) return emptyMap()
        val drugById = drugs.associateBy { it.id }
        return medications.mapNotNull { med ->
            val drugId = med.drugId ?: return@mapNotNull null
            drugById[drugId]?.let { med.id to it }
        }.toMap()
    }

    fun curve(
        logs: List<InjectionLogEntity>,
        nowMs: Long = System.currentTimeMillis(),
        medications: List<MedicationEntity> = emptyList(),
        drugs: List<DrugEntity> = emptyList(),
    ): List<PkCalculator.PkDataPoint> = PkCalculator.generateCurve(
        doses = doseEvents(logs, medications, drugs),
        startTimeMs = nowMs - WINDOW_MS,
        endTimeMs = nowMs + WINDOW_MS,
        stepCount = STEP_COUNT,
        // Scalar fallback for doses whose medication has no linked drug with a half-life.
        halfLifeHours = HALF_LIFE_HOURS,
        absorptionHalfLifeHours = ABSORPTION_HALF_LIFE_HOURS,
    )
}
