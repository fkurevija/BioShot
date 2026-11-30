package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity

/**
 * One place that answers "which dose is next, and for which medication?". The dashboard and the
 * reminder scheduler both resolve through here, so a log is only ever paired with the medication
 * identified by its [InjectionLogEntity.medicationId].
 */
object NextDoseResolver {

    data class NextDose(
        val medication: MedicationEntity,
        val lastLog: InjectionLogEntity?,
        val lastInjectionAt: Long,
        val schedule: ScheduleEngine.ScheduleResult,
    ) {
        val nextDoseTime: Long get() = schedule.nextTimestamp
    }

    /** Newest log belonging to [medicationId]; other medications' logs are never considered. */
    fun lastLogFor(medicationId: Long, logs: List<InjectionLogEntity>): InjectionLogEntity? =
        logs.asSequence().filter { it.medicationId == medicationId }.maxByOrNull { it.timestamp }

    fun forMedication(medication: MedicationEntity, logs: List<InjectionLogEntity>): NextDose {
        val ownLogs = logs.filter { it.medicationId == medication.id }
        val lastLog = ownLogs.maxByOrNull { it.timestamp }
        val lastInjectionAt = lastLog?.timestamp ?: medication.createdAt
        return NextDose(
            medication = medication,
            lastLog = lastLog,
            lastInjectionAt = lastInjectionAt,
            schedule = LoadingDosePolicy.nextDoseFor(medication, ownLogs, lastInjectionAt),
        )
    }

    /** Medication with the earliest upcoming dose; null when no medication is configured. */
    fun soonest(medications: List<MedicationEntity>, logs: List<InjectionLogEntity>): NextDose? =
        medications.map { forMedication(it, logs) }.minByOrNull { it.nextDoseTime }
}
