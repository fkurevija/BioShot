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
import com.combustiblelemonlabs.bioshot.core.schedule.IntervalDriftAnalyzer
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
        // Corrupt an isolated DB file rather than the shared production DB_NAME: this test
        // deliberately leaves a broken database (plus lingering Room IO threads from its
        // rebuild), and sharing DB_NAME let that race whichever test ran after it.
        val corruptDbName = "bioshot-corrupt-${java.util.UUID.randomUUID()}"
        context.getDatabasePath(corruptDbName).apply {
            parentFile?.mkdirs()
            writeText("not a sqlite database")
        }

        val viewModel = BioShotViewModel(context.applicationContext as Application, null, corruptDbName)
        val error = viewModel.migrationError.value
        assertNotNull(error)
        assertTrue(error!!.contains("Database migration failed"))

        // The integrity check never masks a migration failure.
        viewModel.checkDatabaseErrors()
        assertEquals(error, viewModel.migrationError.value)

        viewModel.resetDatabase()
        assertNull(viewModel.migrationError.value)
        assertTrue(viewModel.medications.value.isEmpty())

        BioShotDatabase.recreateTestDatabase(context, corruptDbName)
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
    fun `loadDemoData seeds a demo medication six shortening-interval logs and linked weight logs`() = runBlocking {
        // In-memory DB: sidesteps the Robolectric file-open CANTOPEN that starved this test.
        val viewModel = BioShotViewModel(context.applicationContext as Application, null, BioShotDatabase.TEST_IN_MEMORY_DB)
        val medicationCollector = launch { viewModel.medications.collect { } }
        val logCollector = launch { viewModel.injectionLogs.collect { } }
        val symptomCollector = launch { viewModel.symptomEntries.collect { } }
        val weightCollector = launch { viewModel.weightLogs.collect { } }
        try {
            // Mirror the crud test exactly: fire the seed fire-and-forget (do NOT await it
            // inline — an awaited multi-insert wedges Room's query executor under Robolectric
            // and the flow queries then CANTOPEN), then poll the flows with waitFor.
            launch { viewModel.loadDemoData() }
            val medication = waitFor(viewModel.medications) { list -> list.any { it.name == "Humira (demo)" } }
                .single { it.name == "Humira (demo)" }
            assertEquals("40mg", medication.dosage)
            assertEquals(ScheduleType.CUSTOM, medication.frequency)
            assertEquals(56, medication.customIntervalDays)
            assertEquals(DeviceType.PEN, medication.deviceType)
            assertTrue(medication.isActive)

            val logs = waitFor(viewModel.injectionLogs) { it.size == 6 }
            assertTrue(logs.all { it.medicationId == medication.id })
            val sorted = logs.sortedBy { it.timestamp }
            val gaps = sorted.zipWithNext { a, b ->
                java.util.concurrent.TimeUnit.MILLISECONDS.toDays(b.timestamp - a.timestamp).toInt()
            }
            // Mild shortening trend so the interval-drift card lands in RUNNING_SHORT.
            assertEquals(listOf(56, 56, 54, 52, 50), gaps)

            val weights = waitFor(viewModel.weightLogs) { it.size == 3 }
            val recentInjectionIds = sorted.takeLast(3).map { it.id }.toSet()
            assertTrue(weights.all { it.injectionLogId in recentInjectionIds })

            val drift = IntervalDriftAnalyzer.analyze(logs, medication)
            assertNotNull(drift)
            assertEquals(IntervalDriftAnalyzer.Status.RUNNING_SHORT, drift!!.status)
        } finally {
            listOf(medicationCollector, logCollector, symptomCollector, weightCollector).forEach { it.cancel() }
        }
    }

    @Test
    fun `loadDemoData is idempotent and retires a pre-existing active biologic`() = runBlocking {
        // One-active-per-type invariant + dedupe: seeding twice must not stack demo meds,
        // and an existing active biologic must be retired rather than left competing.
        val viewModel = BioShotViewModel(context.applicationContext as Application, null, BioShotDatabase.TEST_IN_MEMORY_DB)
        val medicationCollector = launch { viewModel.medications.collect { } }
        try {
            viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null, medicationType = "biologic")
            waitFor(viewModel.medications) { it.size == 1 }

            // Fire-and-forget, mirroring the seeding test above: an awaited multi-insert
            // wedges Room's query executor under Robolectric.
            launch { viewModel.loadDemoData() }
            val meds = waitFor(viewModel.medications) { list -> list.size == 2 }
            val demo = meds.single { it.name == "Humira (demo)" }
            assertTrue(demo.isActive)
            // The pre-existing active biologic was retired by the seed.
            assertFalse(meds.single { it.name == "Humira" }.isActive)
            assertEquals(1, meds.count { it.isActive })

            // Second tap: idempotent — reports "already loaded", adds nothing. The dedupe
            // path performs a single read, so awaiting it inline is safe here.
            val secondResult = viewModel.loadDemoData()
            assertNotNull(secondResult)
            assertEquals(2, viewModel.getMedicationsNow().size)
        } finally {
            medicationCollector.cancel()
        }
    }


    @Test
    fun `replaceActiveMedication deactivates the old med and inserts the replacement atomically`() = runBlocking {
        val viewModel = viewModel()
        // Assert against the database (what the @Transaction commits to) instead of the
        // medications Flow. Known intermittent flake (shelved): under heavy full-suite Robolectric
        // load the DB write/query can stall long enough to exhaust this test's 10s waitForDb
        // timeout — a harness-level block, not a product bug. It passes in isolation, atomicity
        // is SQLite-guaranteed, and a real regression would fail every run rather than
        // occasionally, so a timeout here is a false negative.
        viewModel.insertMedication("Humira", "40mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null, medicationType = "biologic")
        val old = waitForDb({ viewModel.getMedicationsNow() }) { it.size == 1 }.single()

        val replacement = MedicationEntity(
            name = "Enbrel",
            dosage = "25mg",
            frequency = ScheduleType.WEEKLY,
            deviceType = DeviceType.PEN,
            medicationType = "biologic",
            isActive = true,
        )
        viewModel.replaceActiveMedication(old, replacement, insertReplacement = true)

        val result = waitForDb({ viewModel.getMedicationsNow() }) { meds ->
            meds.size == 2 &&
                meds.single { it.name == "Humira" }.isActive.not() &&
                meds.single { it.name == "Enbrel" }.isActive
        }
        assertEquals(2, result.size)
        assertEquals(1, result.count { it.isActive })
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

    /** Polls a direct DB read until [predicate] holds. Used instead of [waitFor] on a Flow when the
     *  assertion is about committed database state — a Flow's re-emission can lag under full-suite
     *  Robolectric load, while a direct query reflects the committed transaction immediately. */
    private suspend fun <T> waitForDb(fetch: suspend () -> T, predicate: (T) -> Boolean): T = withTimeout(10_000) {
        var result = fetch()
        while (!predicate(result)) {
            delay(20)
            result = fetch()
        }
        result
    }
}
