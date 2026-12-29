package com.combustiblelemonlabs.bioshot.feature.viewmodel

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.combustiblelemonlabs.bioshot.core.database.BackupCoordinator
import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.SettingsRepositoryRobolectricTest
import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.feature.log.InjectionLogDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ViewModel behaviour that needs a real Android context: database init, migration errors and flows. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BioShotViewModelRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        BioShotDatabase.recreateDatabase(context)
        runBlocking { SettingsRepositoryRobolectricTest.clearDataStore(context) }
        Dispatchers.setMain(UnconfinedTestDispatcher())
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        BioShotDatabase.recreateDatabase(context)
    }

    @Test
    fun `healthy database leaves migration error clear and integrity check stays clear`() {
        val viewModel = viewModel()

        assertNull(viewModel.migrationError.value)
        viewModel.checkDatabaseErrors()

        assertNull(viewModel.migrationError.value)
    }

    @Test
    fun `corrupt database is surfaced as a migration error and reset recovers`() {
        context.getDatabasePath(BackupCoordinator.DB_NAME).apply {
            parentFile?.mkdirs()
            writeText("not a sqlite database")
        }

        val viewModel = viewModel()
        val error = viewModel.migrationError.value
        assertNotNull(error)
        assertTrue(error!!.contains("Database migration failed"))

        // The integrity check never masks a migration failure.
        viewModel.checkDatabaseErrors()
        assertEquals(error, viewModel.migrationError.value)

        viewModel.resetDatabase()
        assertNull(viewModel.migrationError.value)
        assertTrue(viewModel.medications.value.isEmpty())
    }

    @Test
    fun `reset rebinds medication state to the recreated database`() = runBlocking {
        val viewModel = viewModel()
        val collector = launch { viewModel.medications.collect { } }
        try {
            viewModel.insertMedication("Before", "10mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null)
            assertEquals(1, waitFor(viewModel.medications) { it.size == 1 }.size)

            viewModel.resetDatabase()
            assertTrue(waitFor(viewModel.medications) { it.isEmpty() }.isEmpty())

            viewModel.insertMedication("After", "20mg", ScheduleType.DAILY, 1, DeviceType.SYRINGE, null)
            val rebound = waitFor(viewModel.medications) { it.size == 1 && it[0].name == "After" }
            assertEquals("After", rebound.single().name)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `crud methods write through every repository`() = runBlocking {
        val viewModel = viewModel()
        val medicationCollector = launch { viewModel.medications.collect { } }
        val logCollector = launch { viewModel.injectionLogs.collect { } }
        val symptomCollector = launch { viewModel.symptomEntries.collect { } }
        val weightCollector = launch { viewModel.weightLogs.collect { } }
        try {
            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, "note")
            val medication = waitFor(viewModel.medications) { it.size == 1 }.single()
            viewModel.updateMedication(medication.copy(name = "Humira updated"))
            assertEquals("Humira updated", waitFor(viewModel.medications) { it.single().name == "Humira updated" }.single().name)

            viewModel.insertInjectionLog(medication.id, InjectionSite.ABDOMEN_LEFT, "40mg", "LOT", null, 99, listOf("nausea"), 1000L)
            val log = waitFor(viewModel.injectionLogs) { it.size == 1 }.single()
            assertEquals(10, log.painLevel)
            viewModel.updateInjectionLog(log.copy(notes = "updated"))
            assertEquals("updated", waitFor(viewModel.injectionLogs) { it.single().notes == "updated" }.single().notes)
            viewModel.deleteInjectionLog(log.copy(notes = "updated"))
            assertTrue(waitFor(viewModel.injectionLogs) { it.isEmpty() }.isEmpty())

            viewModel.insertSymptomEntry(99, "Flare", "note", listOf("joint"))
            val symptom = waitFor(viewModel.symptomEntries) { it.size == 1 }.single()
            assertEquals(10, symptom.severity)
            viewModel.deleteSymptomEntry(symptom)
            assertTrue(waitFor(viewModel.symptomEntries) { it.isEmpty() }.isEmpty())

            viewModel.insertWeightLog(180.5, "lbs", 20.0, 90.0, "weigh-in", 2000L)
            val weight = waitFor(viewModel.weightLogs) { it.size == 1 }.single()
            assertEquals(180.5, weight.weight, 0.0)
            viewModel.deleteWeightLog(weight)
            assertTrue(waitFor(viewModel.weightLogs) { it.isEmpty() }.isEmpty())

            viewModel.deleteMedication(medication.copy(name = "Humira updated"))
            assertTrue(waitFor(viewModel.medications) { it.isEmpty() }.isEmpty())
        } finally {
            listOf(medicationCollector, logCollector, symptomCollector, weightCollector).forEach { it.cancel() }
        }
    }

    @Test
    fun `replaceActiveMedication deactivates the old med and inserts the replacement atomically`() = runBlocking {
        val viewModel = viewModel()
        val collector = launch { viewModel.medications.collect { } }
        try {
            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null, medicationType = "biologic")
            val old = waitFor(viewModel.medications) { it.size == 1 }.single()

            val replacement = MedicationEntity(
                name = "Enbrel",
                dosage = "25mg",
                frequency = ScheduleType.WEEKLY,
                deviceType = DeviceType.PEN,
                medicationType = "biologic",
                isActive = true,
            )
            viewModel.replaceActiveMedication(old, replacement, insertReplacement = true)

            val result = waitFor(viewModel.medications) { meds ->
                meds.size == 2 &&
                    meds.single { it.name == "Humira" }.isActive.not() &&
                    meds.single { it.name == "Enbrel" }.isActive
            }
            assertEquals(2, result.size)
            assertEquals(1, result.count { it.isActive })
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `replaceActiveMedication updates the edited med in place without inserting a duplicate`() = runBlocking {
        val viewModel = viewModel()
        val collector = launch { viewModel.medications.collect { } }
        try {
            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null, medicationType = "biologic")
            val humira = waitFor(viewModel.medications) { it.size == 1 }.single()
            viewModel.insertMedication("Ozempic", "0.5mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null, medicationType = "small_molecule")
            val ozempic = waitFor(viewModel.medications) { it.size == 2 }.first { it.name == "Ozempic" }

            // Editing Ozempic's type to biologic collides with the active Humira: the
            // Replace action deactivates Humira and updates Ozempic in place (no insert).
            viewModel.replaceActiveMedication(
                deactivated = humira,
                replacement = ozempic.copy(medicationType = "biologic"),
                insertReplacement = false,
            )

            val result = waitFor(viewModel.medications) { meds ->
                meds.size == 2 &&
                    meds.single { it.name == "Humira" }.isActive.not() &&
                    meds.single { it.name == "Ozempic" }.medicationType == "biologic" &&
                    meds.single { it.name == "Ozempic" }.isActive
            }
            assertEquals(2, result.size)
            assertEquals(ozempic.id, result.single { it.name == "Ozempic" }.id)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `pain level below zero is clamped and negative reminder state still logs the injection`() = runBlocking {
        val viewModel = viewModel()
        val medicationCollector = launch { viewModel.medications.collect { } }
        val logCollector = launch { viewModel.injectionLogs.collect { } }
        try {
            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null)
            val medication = waitFor(viewModel.medications) { it.size == 1 }.single()
            viewModel.insertInjectionLog(medication.id, InjectionSite.THIGH_RIGHT, "40mg", null, null, -3, emptyList(), 3000L)

            val log = waitFor(viewModel.injectionLogs) { it.size == 1 }.single()
            assertEquals(0, log.painLevel)
            assertFalse(viewModel.remindersEnabled.value)
        } finally {
            medicationCollector.cancel()
            logCollector.cancel()
        }
    }

    @Test
    fun `draft insert persists IV infusion fields and clamps reaction severity`() = runBlocking {
        val viewModel = viewModel()
        val medicationCollector = launch { viewModel.medications.collect { } }
        val logCollector = launch { viewModel.injectionLogs.collect { } }
        try {
            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null)
            val medication = waitFor(viewModel.medications) { it.size == 1 }.single()

            viewModel.insertInjectionLog(
                InjectionLogDraft(
                    medicationId = medication.id,
                    site = InjectionSite.ABDOMEN_LEFT,
                    dosageGiven = "200mg",
                    timestamp = 4000L,
                    kind = AdministrationKind.IV_INFUSION,
                    infusionStartedAt = 3600_000L,
                    infusionEndedAt = 7200_000L,
                    premedication = "diphenhydramine",
                    reactionSeverity = 9, // out of range, must clamp to 4
                    facility = "Infusion Center",
                )
            )
            val ivLog = waitFor(viewModel.injectionLogs) { it.size == 1 }.single()
            assertEquals(AdministrationKind.IV_INFUSION, ivLog.kind)
            assertEquals(3600_000L, ivLog.infusionStartedAt)
            assertEquals(7200_000L, ivLog.infusionEndedAt)
            assertEquals("diphenhydramine", ivLog.premedication)
            assertEquals(4, ivLog.reactionSeverity)
            assertEquals("Infusion Center", ivLog.facility)

            // An SC draft must never carry infusion fields, even if the form passed some.
            viewModel.insertInjectionLog(
                InjectionLogDraft(
                    medicationId = medication.id,
                    site = InjectionSite.THIGH_LEFT,
                    dosageGiven = "40mg",
                    timestamp = 5000L,
                    kind = AdministrationKind.SC_INJECTION,
                    infusionStartedAt = 1000L,
                    infusionEndedAt = 2000L,
                    premedication = "should be dropped",
                    reactionSeverity = 2,
                    facility = "should be dropped",
                )
            )
            val scLog = waitFor(viewModel.injectionLogs) { it.size == 2 }.single { it.timestamp == 5000L }
            assertEquals(AdministrationKind.SC_INJECTION, scLog.kind)
            assertNull(scLog.infusionStartedAt)
            assertNull(scLog.infusionEndedAt)
            assertNull(scLog.premedication)
            assertNull(scLog.reactionSeverity)
            assertNull(scLog.facility)
        } finally {
            medicationCollector.cancel()
            logCollector.cancel()
        }
    }

    private fun viewModel() = BioShotViewModel(context.applicationContext as Application)

    private suspend fun <T> waitFor(flow: StateFlow<T>, predicate: (T) -> Boolean): T = withTimeout(10_000) {
        while (!predicate(flow.value)) delay(20)
        flow.value
    }
}
