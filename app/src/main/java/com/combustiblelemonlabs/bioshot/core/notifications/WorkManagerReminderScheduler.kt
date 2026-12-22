package com.combustiblelemonlabs.bioshot.core.notifications

import android.content.Context
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduler
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduleRequest

/** Production [ReminderScheduler] backed by WorkManager. */
class WorkManagerReminderScheduler(
    private val context: Context,
) : ReminderScheduler {
    override fun scheduleReminders(request: ReminderScheduleRequest) {
        NotificationScheduler.scheduleReminders(
            context = context,
            medicationId = request.medicationId,
            nextDoseTimeMs = request.nextDoseTimeMs,
            medicationName = request.medicationName,
            dosage = request.dosage,
            remindersEnabled = request.remindersEnabled,
            reminders = request.reminders,
            preferredHour = request.preferredHour,
            preferredMinute = request.preferredMinute,
        )
    }

    override fun cancelAll() {
        NotificationScheduler.cancelReminders(context)
    }
}
