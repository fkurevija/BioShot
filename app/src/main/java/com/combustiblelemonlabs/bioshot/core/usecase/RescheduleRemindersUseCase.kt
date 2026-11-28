package com.combustiblelemonlabs.bioshot.core.usecase

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.schedule.ScheduleEngine

/**
 * Recomputes the next dose for every medication from the newest injection log for that medication
 * and (re)schedules its reminders. Call this from settings changes and after an injection is logged.
 * With no enabled reminders, all stale work is cancelled.
 */
class RescheduleRemindersUseCase(
    private val scheduler: ReminderScheduler,
) {
    operator fun invoke(
        medications: List<MedicationEntity>,
        injectionLogs: List<InjectionLogEntity>,
        remindersEnabled: Boolean,
        reminders: List<CustomReminder>,
        preferredHour: Int = -1,
        preferredMinute: Int = -1,
    ) {
        scheduler.cancelAll()
        if (!remindersEnabled || reminders.isEmpty() || medications.isEmpty()) return

        medications.forEach { medication ->
            val newestLog = injectionLogs
                .asSequence()
                .filter { it.medicationId == medication.id }
                .maxByOrNull { it.timestamp }
            val lastInjectionTime = newestLog?.timestamp ?: medication.createdAt
            val nextDose = ScheduleEngine.calculateNextInjection(
                lastInjectionDate = lastInjectionTime,
                scheduleType = medication.frequency,
                customIntervalDays = medication.customIntervalDays,
            ).nextTimestamp

            scheduler.scheduleReminders(
                ReminderScheduleRequest(
                    medicationId = medication.id,
                    nextDoseTimeMs = nextDose,
                    medicationName = medication.name,
                    dosage = medication.dosage,
                    reminders = reminders,
                    preferredHour = preferredHour,
                    preferredMinute = preferredMinute,
                )
            )
        }
    }
}
