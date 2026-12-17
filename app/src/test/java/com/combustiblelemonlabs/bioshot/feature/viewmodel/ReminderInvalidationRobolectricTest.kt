package com.combustiblelemonlabs.bioshot.feature.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.SettingsRepositoryRobolectricTest
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.ReminderUnit
import com.combustiblelemonlabs.bioshot.core.schedule.NextDoseResolver
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduleRequest
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

/** Every repository mutation must funnel through one reminder-invalidation hook. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReminderInvalidationRobolectricTest {

    /**
     * Records scheduler calls as observable state. Tests wait on this state with a predicate
     * (no sleeps, no polling, no call counters), so a missed or repeated call cannot race the test.
     */
    private class RecordingScheduler : ReminderScheduler {
        private val _requests = MutableStateFlow<List<ReminderScheduleRequest>>(emptyList())
        val requests: StateFlow<List<ReminderScheduleRequest>> = _requests.asStateFlow()

        override fun scheduleReminders(request: ReminderScheduleRequest) {
            _requests.update { current -> current.filterNot { it.medicationId == request.medicationId } + request }
        }

        override fun cancelAll() {
            _requests.value = emptyList()
        }
    }

    private lateinit var context: Context
        /** Unique per test, so no test ever shares a database file with another. */
        private lateinit var dbName: String
        /**
         * The ViewModel owns a viewModelScope with active stateIn/reschedule jobs. It must be cancelled
         * before Dispatchers.resetMain(), otherwise resetMain races with a coroutine still on Main.
         */
        private lateinit var viewModel: BioShotViewModel

    private fun plusDays(timestamp: Long, days: Int) = java.util.Calendar.getInstance().apply {
        timeInMillis = timestamp
        add(java.util.Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "rt_${UUID.randomUUID().toString().take(8)}"
        BioShotDatabase.recreateTestDatabase(context, dbName)
        runBlocking { SettingsRepositoryRobolectricTest.clearDataStore(context) }
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
        fun tearDown() {
            // The ViewModel's scope holds active stateIn/reschedule jobs on Dispatchers.Main. Cancel it
            // before resetting Main, otherwise resetMain can race with a live coroutine and throw.
            if (::viewModel.isInitialized) viewModel.viewModelScope.coroutineContext[Job]?.cancel()
            Dispatchers.resetMain()
            BioShotDatabase.recreateTestDatabase(context, dbName)
        }

    @Test
    fun `newest_log_deletion_reschedules_from_creation`() = runBlocking<Unit> {
        val scheduler = RecordingScheduler()
        val viewModel = BioShotViewModel(context.applicationContext as Application, scheduler, dbName)
        assertNull("database failed to open: ${viewModel.migrationError.value}", viewModel.migrationError.value)
        val medCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.medications.collect { } }
        val logCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.injectionLogs.collect { } }
        val settingsCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.remindersEnabled.collect { } }
        try {
            viewModel.setRemindersEnabled(true)
            viewModel.setCustomReminders(listOf(CustomReminder("daily", 1, ReminderUnit.DAYS)))
            viewModel.remindersEnabled.awaitValue("reminders enabled") { it }

            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null)
            val medication = viewModel.medications
                .awaitValue("exactly one medication row") { it.size == 1 }
                .single()
            scheduler.awaitRequests("medication scheduled") { it.size == 1 }

            val logTimestamp = 1_000L
            viewModel.insertInjectionLog(
                medication.id, InjectionSite.ABDOMEN_LEFT, "40mg", null, null, null, emptyList(), logTimestamp,
            )
            val log = viewModel.injectionLogs
                .awaitValue("exactly one injection log row") { it.size == 1 }
                .single()
            val doseAfterLog = expectedDoseFor(medication, listOf(log))
            assertTrue(doseAfterLog > logTimestamp)
            scheduler.awaitRequests("schedule recomputed from the log") { requests ->
                requests.singleOrNull()?.nextDoseTimeMs == doseAfterLog
            }

            viewModel.deleteInjectionLog(log)
            viewModel.injectionLogs.awaitValue("injection log removed") { it.isEmpty() }
            // With the log gone, the dose is recomputed from the medication's creation date.
            scheduler.awaitRequests("schedule recomputed from creation date") { requests ->
                requests.singleOrNull()?.nextDoseTimeMs == plusDays(medication.createdAt, 7)
            }
        } finally {
            medCollector.cancel()
            logCollector.cancel()
            settingsCollector.cancel()
        }
    }

    @Test
    fun `deleting a medication cancels its reminders`() = runBlocking<Unit> {
        val scheduler = RecordingScheduler()
        val viewModel = BioShotViewModel(context.applicationContext as Application, scheduler, dbName)
        val medCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.medications.collect { } }
        val settingsCollector = CoroutineScope(Dispatchers.Main).launch { viewModel.remindersEnabled.collect { } }
        try {
            viewModel.setRemindersEnabled(true)
            viewModel.setCustomReminders(listOf(CustomReminder("daily", 1, ReminderUnit.DAYS)))
            viewModel.remindersEnabled.awaitValue("reminders enabled") { it }

            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null)
            val medication = viewModel.medications
                .awaitValue("exactly one medication row") { it.size == 1 }
                .single()
            scheduler.awaitRequests("medication scheduled") { it.size == 1 }

            viewModel.deleteMedication(medication)
            viewModel.medications.awaitValue("medication removed") { it.isEmpty() }
            scheduler.awaitRequests("reminders cancelled") { it.isEmpty() }
        } finally {
            medCollector.cancel()
            settingsCollector.cancel()
        }
    }

    /** Same resolver the production reschedule path uses, applied to the logs we expect it to see. */
    private fun expectedDoseFor(medication: MedicationEntity, logs: List<InjectionLogEntity>): Long =
        NextDoseResolver.forMedication(medication, logs).nextDoseTime

    /** Suspends until the flow value matches; on timeout, fails with the last observed value. */
    private suspend fun <T> StateFlow<T>.awaitValue(description: String, predicate: (T) -> Boolean): T =
        try {
            withTimeout(10_000) { first { predicate(it) } }
        } catch (e: TimeoutCancellationException) {
            throw AssertionError("Timed out waiting for $description; last value: $value", e)
        }

    private suspend fun RecordingScheduler.awaitRequests(
        description: String,
        predicate: (List<ReminderScheduleRequest>) -> Boolean,
    ): List<ReminderScheduleRequest> = requests.awaitValue(description, predicate)
}
