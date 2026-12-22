package com.combustiblelemonlabs.bioshot.core.notifications

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduleRequest
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The production scheduler must honour the opt-in flag carried on each request. */
@RunWith(RobolectricTestRunner::class)
class WorkManagerReminderSchedulerRobolectricTest {

    private lateinit var context: Context
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        workManager = WorkManager.getInstance(context)
        workManager.cancelAllWork().result.get()
    }

    @Test
    fun `reminders disabled on the request enqueue nothing`() {
        WorkManagerReminderScheduler(context).scheduleReminders(request(remindersEnabled = false))

        assertTrue(enqueuedWork().isEmpty())
    }

    @Test
    fun `request without an explicit flag defaults to opt-out and enqueues nothing`() {
        val defaults = ReminderScheduleRequest(
            medicationId = 7L,
            nextDoseTimeMs = System.currentTimeMillis() + FIFTEEN_DAYS_MS,
            medicationName = "Humira",
            dosage = "40mg",
            reminders = CustomReminder.DEFAULT_REMINDERS,
        )
        WorkManagerReminderScheduler(context).scheduleReminders(defaults)

        assertTrue(enqueuedWork().isEmpty())
    }

    @Test
    fun `reminders enabled on the request enqueue work`() {
        WorkManagerReminderScheduler(context).scheduleReminders(request(remindersEnabled = true))

        assertTrue(enqueuedWork().isNotEmpty())
    }

    private fun request(remindersEnabled: Boolean) = ReminderScheduleRequest(
        medicationId = 7L,
        nextDoseTimeMs = System.currentTimeMillis() + FIFTEEN_DAYS_MS,
        medicationName = "Humira",
        dosage = "40mg",
        reminders = CustomReminder.DEFAULT_REMINDERS,
        remindersEnabled = remindersEnabled,
    )

    private fun enqueuedWork(): List<WorkInfo> =
        workManager.getWorkInfosByTag(WORK_PREFIX).get().filter { it.state == WorkInfo.State.ENQUEUED }

    companion object {
        private const val WORK_PREFIX = "bioshot_reminder_"
        private const val FIFTEEN_DAYS_MS = 15L * 24 * 60 * 60 * 1000
    }
}
