package com.combustiblelemonlabs.bioshot.core.usecase

import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder

/**
 * One medication's reminder schedule request, independent of Android/WorkManager.
 * [remindersEnabled] carries the user's opt-in preference; it defaults to false so a caller
 * that forgets to set it cannot enqueue notifications.
 */
data class ReminderScheduleRequest(
    val medicationId: Long,
    val nextDoseTimeMs: Long,
    val medicationName: String,
    val dosage: String,
    val reminders: List<CustomReminder>,
    val preferredHour: Int = -1,
    val preferredMinute: Int = -1,
    val remindersEnabled: Boolean = false,
)

/** Boundary for scheduling work; production delegates to NotificationScheduler. */
interface ReminderScheduler {
    fun scheduleReminders(request: ReminderScheduleRequest)
    fun cancelAll()
}
