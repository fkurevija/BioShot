package com.combustiblelemonlabs.bioshot.core.usecase

import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder

/** One medication's reminder schedule request, independent of Android/WorkManager. */
data class ReminderScheduleRequest(
    val medicationId: Long,
    val nextDoseTimeMs: Long,
    val medicationName: String,
    val dosage: String,
    val reminders: List<CustomReminder>,
    val preferredHour: Int = -1,
    val preferredMinute: Int = -1,
)

/** Boundary for scheduling work; production delegates to NotificationScheduler. */
interface ReminderScheduler {
    fun scheduleReminders(request: ReminderScheduleRequest)
    fun cancelAll()
}
