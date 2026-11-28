package com.combustiblelemonlabs.bioshot.core.notifications

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** WorkManager scheduling, unique names, tagging and cancellation on Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationSchedulerRobolectricTest {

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
    fun `disabled reminders and empty reminder lists enqueue nothing`() {
        val future = System.currentTimeMillis() + FIFTEEN_DAYS_MS
        NotificationScheduler.scheduleReminders(
            context = context,
            medicationId = 42L,
            nextDoseTimeMs = future,
            medicationName = "Humira",
            dosage = "40mg",
            remindersEnabled = false,
            reminders = CustomReminder.DEFAULT_REMINDERS,
        )
        NotificationScheduler.scheduleReminders(
            context = context,
            medicationId = 42L,
            nextDoseTimeMs = future,
            medicationName = "Humira",
            dosage = "40mg",
            remindersEnabled = true,
            reminders = emptyList(),
        )

        assertTrue(taggedWork().isEmpty())
    }

    @Test
    fun `scheduled reminders are tagged uniquely per medication and carry worker input`() {
        val future = System.currentTimeMillis() + FIFTEEN_DAYS_MS
        NotificationScheduler.scheduleReminders(
            context = context,
            medicationId = 42L,
            nextDoseTimeMs = future,
            medicationName = "Humira",
            dosage = "40mg",
            remindersEnabled = true,
            reminders = CustomReminder.DEFAULT_REMINDERS,
        )
        NotificationScheduler.scheduleReminders(
            context = context,
            medicationId = 43L,
            nextDoseTimeMs = future,
            medicationName = "Stelara",
            dosage = "90mg",
            remindersEnabled = true,
            reminders = CustomReminder.DEFAULT_REMINDERS,
        )

        val work = taggedWork()
        assertEquals(4, work.size)
        assertTrue(work.all { it.tags.contains(WORK_PREFIX) })
        assertEquals(1, workManager.getWorkInfosForUniqueWork("${WORK_PREFIX}42_default_1d").get().size)
        assertEquals(1, workManager.getWorkInfosForUniqueWork("${WORK_PREFIX}42_default_1w").get().size)
        assertEquals(1, workManager.getWorkInfosForUniqueWork("${WORK_PREFIX}43_default_1d").get().size)
        assertEquals(1, workManager.getWorkInfosForUniqueWork("${WORK_PREFIX}43_default_1w").get().size)

        val oneDay = workManager.getWorkInfosForUniqueWork("${WORK_PREFIX}42_default_1d").get().single()
        assertTrue(oneDay.tags.any { it.contains("InjectionReminderWorker") })
    }

    @Test
    fun `rescheduling the same medication reminder replaces rather than duplicates work`() {
        val future = System.currentTimeMillis() + FIFTEEN_DAYS_MS
        repeat(3) {
            NotificationScheduler.scheduleReminders(
                context = context,
                medicationId = 42L,
                nextDoseTimeMs = future,
                medicationName = "Humira",
                dosage = "40mg",
                remindersEnabled = true,
                reminders = CustomReminder.DEFAULT_REMINDERS,
            )
        }

        assertEquals(2, taggedWork().size)
    }

    @Test
    fun `cancelReminders cancels tagged work and legacy untagged unique work`() {
        val future = System.currentTimeMillis() + FIFTEEN_DAYS_MS
        NotificationScheduler.scheduleReminders(
            context = context,
            medicationId = 42L,
            nextDoseTimeMs = future,
            medicationName = "Humira",
            dosage = "40mg",
            remindersEnabled = true,
            reminders = CustomReminder.DEFAULT_REMINDERS,
        )
        val legacyRequest = OneTimeWorkRequestBuilder<InjectionReminderWorker>()
            .setInitialDelay(1, java.util.concurrent.TimeUnit.HOURS)
            .build()
        workManager.enqueueUniqueWork(
            "${WORK_PREFIX}default_1d",
            ExistingWorkPolicy.REPLACE,
            legacyRequest,
        )
        NotificationScheduler.cancelReminders(context)

        val remaining = taggedWork()
        assertTrue(remaining.isEmpty() || remaining.all { it.state == WorkInfo.State.CANCELLED })
        assertEquals(WorkInfo.State.CANCELLED, workManager.getWorkInfoById(legacyRequest.id).get()!!.state)
    }

    @Test
    fun `past dose times are not scheduled`() {
        NotificationScheduler.scheduleReminders(
            context = context,
            medicationId = 42L,
            nextDoseTimeMs = System.currentTimeMillis() - FIFTEEN_DAYS_MS,
            medicationName = "Humira",
            dosage = "40mg",
            remindersEnabled = true,
            reminders = CustomReminder.DEFAULT_REMINDERS,
        )

        assertTrue(taggedWork().isEmpty())
    }

    private fun taggedWork() = workManager.getWorkInfosByTag(WORK_PREFIX).get().toList()

    companion object {
        private const val WORK_PREFIX = "bioshot_reminder_"
        private const val FIFTEEN_DAYS_MS = 15L * 24 * 60 * 60 * 1000
    }
}
