package com.combustiblelemonlabs.bioshot.core.usecase

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.schedule.NextDoseResolver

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
        // remindersEnabled defaults to false in SettingsRepository; nothing to schedule if off.
        if (!remindersEnabled || reminders.isEmpty() || medications.isEmpty()) return

        medications.forEach { medication ->
            // Same resolver the dashboard uses: a log is keyed by medicationId, never by
            // list position, and loading intervals reach ScheduleEngine through one path.
            val nextDose = NextDoseResolver.forMedication(medication, injectionLogs).nextDoseTime

            scheduler.scheduleReminders(
                ReminderScheduleRequest(
                    medicationId = medication.id,
                    nextDoseTimeMs = nextDose,
                    medicationName = medication.name,
                    dosage = medication.dosage,
                    reminders = reminders,
                    preferredHour = preferredHour,
                    preferredMinute = preferredMinute,
                    remindersEnabled = remindersEnabled,
                )
            )
        }
    }
}
