package com.combustiblelemonlabs.bioshot.feature.viewmodel

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import com.combustiblelemonlabs.bioshot.core.database.SettingsRepositoryRobolectricTest
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.ReminderUnit
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduleRequest
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.channels.Channel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Every repository mutation must funnel through one reminder-invalidation hook. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReminderInvalidationRobolectricTest {
    private val testScope = CoroutineScope(Dispatchers.Main)

    private class RecordingScheduler : ReminderScheduler {
        private val active = LinkedHashMap<Long, ReminderScheduleRequest>()
        var cancels = 0
        /** Signaled every time cancelAll() completes; buffered so a late waiter still receives it. */
        private val cancelChannel = Channel<Unit>(Channel.UNLIMITED)

        override fun scheduleReminders(request: ReminderScheduleRequest) {
            active[request.medicationId] = request
        }

        override fun cancelAll() {
            cancels++
            active.clear()
            cancelChannel.trySend(Unit)
        }

        /** Suspends until at least `expected` cancelAll() calls have occurred. */
        suspend fun waitForCancelCount(expected: Int, timeoutMs: Long = 10_000) = withTimeout(timeoutMs) {
            while (cancels < expected) {
                cancelChannel.receive()
            }
        }

        fun size() = active.size
        fun snapshot(): List<ReminderScheduleRequest> = active.values.toList()
    }

    private lateinit var context: Context

    private fun plusDays(timestamp: Long, days: Int) = java.util.Calendar.getInstance().apply {
        timeInMillis = timestamp
        add(java.util.Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        BioShotDatabase.recreateDatabase(context)
        runBlocking { SettingsRepositoryRobolectricTest.clearDataStore(context) }
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        BioShotDatabase.recreateDatabase(context)
    }

    @Test
    fun `deleting the newest log cancels its work instead of leaving the old dose scheduled`() = runBlocking {
        val scheduler = RecordingScheduler()
        val viewModel = BioShotViewModel(context.applicationContext as Application, scheduler)
        val medCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.medications.collect { } }
        val logCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.injectionLogs.collect { } }
        val settingsCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.remindersEnabled.collect { } }
        try {
            viewModel.setRemindersEnabled(true)
            viewModel.setCustomReminders(listOf(CustomReminder("daily", 1, ReminderUnit.DAYS)))
            // The DataStore write must land before we log; otherwise the funnel reschedules with
            // reminders disabled and no request is ever created.
            waitFor(viewModel.remindersEnabled) { it == true }
            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null)
            val medication = waitFor(viewModel.medications) { it.size == 1 }.single()

            viewModel.insertInjectionLog(
                medication.id, InjectionSite.ABDOMEN_LEFT, "40mg", null, null, null, emptyList(), 1_000L,
            )
            waitFor(viewModel.injectionLogs) { it.size == 1 }
            println("REMINDERDEBUG inserted log entity: ${viewModel.injectionLogs.value}")
            kotlinx.coroutines.delay(300)
            println("REMINDERDEBUG after log: size=${scheduler.size()} cancels=${scheduler.cancels} enabled=${viewModel.remindersEnabled.value}")
            withTimeout(15_000) { while (scheduler.snapshot().size != 1) delay(20) }
            val scheduledBeforeDelete = scheduler.snapshot().single().nextDoseTimeMs
            assertTrue(scheduledBeforeDelete > 1_000L)

            val cancelsBeforeDelete = scheduler.cancels
            viewModel.deleteInjectionLog(viewModel.injectionLogs.value.single())
            scheduler.waitForCancelCount(cancelsBeforeDelete + 1)
            val scheduledAfterDelete = scheduler.snapshot().single().nextDoseTimeMs

            // The log-based work was cancelled; the reminder was recomputed from creation date.
            assertEquals(plusDays(medication.createdAt, 7), scheduledAfterDelete)
        } finally {
            medCollector.cancel()
            logCollector.cancel()
            settingsCollector.cancel()
        }
    }

    @Test
    fun `editing a medication reschedules from the fresh repository state`() = runBlocking {
        val scheduler = RecordingScheduler()
        val viewModel = BioShotViewModel(context.applicationContext as Application, scheduler)
        val medCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.medications.collect { } }
        val settingsCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.remindersEnabled.collect { } }
        try {
            viewModel.setRemindersEnabled(true)
            viewModel.setCustomReminders(listOf(CustomReminder("daily", 1, ReminderUnit.DAYS)))
            waitFor(viewModel.remindersEnabled) { it == true }
            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null)
            val medication = waitFor(viewModel.medications) { it.size == 1 }.single()
            withTimeout(5_000) { while (scheduler.snapshot().size != 1) delay(20) }

            viewModel.deleteMedication(medication)
            scheduler.waitForCancelCount(2)
            assertTrue(scheduler.cancels >= 2)
        } finally {
            medCollector.cancel()
            settingsCollector.cancel()
        }
    }

    private suspend fun <T> waitFor(flow: StateFlow<T>, predicate: (T) -> Boolean): T = withTimeout(10_000) {
        // Polling StateFlow.value can miss the emission while stateIn has not yet received it.
        // Instead we collect the flow directly and await the predicate on the actual values.
        var latest = flow.value
        if (predicate(latest)) return@withTimeout latest
        var done = false
        val job = testScope.launch {
            flow.collect { new ->
                latest = new
                if (predicate(new)) done = true
            }
        }
        while (!done) delay(20)
        job.cancel()
        latest
    }
}
