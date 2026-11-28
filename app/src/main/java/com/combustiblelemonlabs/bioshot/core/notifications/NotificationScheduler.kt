package com.combustiblelemonlabs.bioshot.core.notifications

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

object NotificationScheduler {

    private const val LEGACY_WORK_NAME = "bioshot_injection_reminder_work"
    private const val WORK_PREFIX = "bioshot_reminder_"

    /**
     * Schedules one medication's reminders. Does not cancel other medications' work; call
     * [cancelReminders] once before scheduling a full set (the rescheduling use case does this).
     */
    fun scheduleReminders(
        context: Context,
        medicationId: Long,
        nextDoseTimeMs: Long,
        medicationName: String,
        dosage: String,
        remindersEnabled: Boolean,
        reminders: List<CustomReminder>,
        preferredHour: Int = -1,
        preferredMinute: Int = -1,
    ) {
        if (!remindersEnabled || reminders.isEmpty()) return

        reminders.forEach { reminder ->
            val targetCalendar = Calendar.getInstance(TimeZone.getDefault()).apply {
                timeInMillis = nextDoseTimeMs - reminder.offsetMs
                if (((reminder.unit == ReminderUnit.DAYS) || (reminder.unit == ReminderUnit.WEEKS)) && (preferredHour >= 0) && (preferredMinute >= 0)) {
                    set(Calendar.HOUR_OF_DAY, preferredHour)
                    set(Calendar.MINUTE, preferredMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }

            val delayMs = targetCalendar.timeInMillis - System.currentTimeMillis()
            if (delayMs > 0) {
                val inputData = Data.Builder()
                    .putString("medicationName", medicationName)
                    .putString("dosage", dosage)
                    .putString("reminderLabel", reminder.getNotificationTextLabel())
                    .putInt("notificationId", notificationIdFor(medicationId, reminder.id))
                    .build()

                val workRequest = OneTimeWorkRequestBuilder<InjectionReminderWorker>()
                    .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                    .setInputData(inputData)
                    .addTag(WORK_PREFIX)
                    .build()

                val uniqueName = "$WORK_PREFIX${medicationId}_${reminder.id}"
                WorkManager.getInstance(context).enqueueUniqueWork(
                    uniqueName,
                    ExistingWorkPolicy.REPLACE,
                    workRequest,
                )
            }
        }
    }

    fun cancelReminders(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(LEGACY_WORK_NAME)
        workManager.cancelAllWorkByTag(WORK_PREFIX)
        // Old releases keyed unique work by reminder id only and had no tag.
        CustomReminder.DEFAULT_REMINDERS.forEach { reminder ->
            workManager.cancelUniqueWork("$WORK_PREFIX${reminder.id}")
        }
    }

    /** Stable per-medication, per-reminder notification id; avoids cross-medication collisions. */
    internal fun notificationIdFor(medicationId: Long, reminderId: String): Int {
        val hash = 31 * medicationId.hashCode() + reminderId.hashCode()
        return (hash and Int.MAX_VALUE).let { if (it == 0) 1 else it }
    }
}
