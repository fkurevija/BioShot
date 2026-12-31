package com.combustiblelemonlabs.bioshot.core.database

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.ReminderUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Real Room + DataStore backup round trips, run on Robolectric without an emulator. */
@RunWith(RobolectricTestRunner::class)
class BackupCoordinatorRobolectricTest {

    private lateinit var context: Context
    private lateinit var database: BioShotDatabase
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        BioShotDatabase.recreateDatabase(context)
        runTest { SettingsRepositoryRobolectricTest.clearDataStore(context) }
        database = BioShotDatabase.getDatabase(context)
        settings = SettingsRepository(context)
    }

    @After
    fun tearDown() {
        BioShotDatabase.recreateDatabase(context)
    }

    @Test
    fun `export writes a versioned snapshot with all five tables and settings`() = runTest {
        seedRows()
        settings.setForceDark(true)
        val json = BackupCoordinator.exportJson(context)

        assertTrue(json.contains("\"schemaVersion\":7"))
        assertTrue(json.contains("\"timestamp\""))
        assertTrue(json.contains("\"medications\""))
        assertTrue(json.contains("\"injection_logs\""))
        assertTrue(json.contains("\"symptom_entries\""))
        assertTrue(json.contains("\"weight_logs\""))
        assertTrue(json.contains("\"drugs\""))
        assertTrue(json.contains("\"settings\""))
        assertTrue(json.contains("Humira"))
    }

    @Test
    fun `overwrite import restores rows and settings from the exported snapshot`() = runTest {
        seedRows()
        settings.setForceDark(true)
        settings.setReminderTime(9, 30)
        settings.setCustomReminders(listOf(CustomReminder("custom", 2, ReminderUnit.HOURS)))
        val snapshot = BackupCoordinator.exportJson(context)

        database.medicationDao().deleteAllMedications()
        database.injectionLogDao().deleteAllInjectionLogs()
        database.symptomDao().deleteAllSymptomEntries()
        database.weightDao().deleteAllWeightLogs()
        settings.setForceDark(false)
        settings.setReminderTime(1, 2)

        val result = BackupCoordinator.importJson(context, snapshot, BackupCoordinator.ConflictStrategy.OVERWRITE)
        assertTrue(result.isSuccess)

        assertEquals(listOf(medication()), database.medicationDao().getAllMedicationsList())
        assertEquals(listOf(log()), database.injectionLogDao().getAllInjectionLogsList())
        assertEquals(listOf(symptom()), database.symptomDao().getAllSymptomEntriesList())
        assertEquals(listOf(weight()), database.weightDao().getAllWeightLogsList())
        assertTrue(settings.forceDark.first())
        assertEquals(9, settings.reminderHour.first())
        assertEquals(30, settings.reminderMinute.first())
        assertEquals(listOf(CustomReminder("custom", 2, ReminderUnit.HOURS)), settings.customReminders.first())
    }

    @Test
    fun `newer schema version is rejected without touching existing rows`() = runTest {
        database.medicationDao().insertMedication(medication())
        val backup = """{"schemaVersion":99,"tables":{"medications":[],"injection_logs":[],"symptom_entries":[],"weight_logs":[]}}"""

        val result = BackupCoordinator.importJson(context, backup, BackupCoordinator.ConflictStrategy.OVERWRITE)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("newer than app version") == true)
        assertEquals(1, database.medicationDao().getAllMedicationsList().size)
    }

    @Test
    fun `older schema version is accepted`() = runTest {
        database.medicationDao().insertMedication(medication())
        val backup = """{"schemaVersion":5,"tables":{"medications":[],"injection_logs":[],"symptom_entries":[],"weight_logs":[]}}"""

        val result = BackupCoordinator.importJson(context, backup, BackupCoordinator.ConflictStrategy.OVERWRITE)

        assertTrue(result.isSuccess)
    }

    @Test
    fun `missing schema version is rejected`() = runTest {
        val backup = """{"tables":{"medications":[],"injection_logs":[],"symptom_entries":[],"weight_logs":[]}}"""
        val result = BackupCoordinator.importJson(context, backup, BackupCoordinator.ConflictStrategy.MERGE)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("schemaVersion") == true)
    }

    @Test
    fun `merge import keeps existing rows and assigns new ids`() = runTest {
        database.medicationDao().insertMedication(medication())
        val backup = """{"schemaVersion":6,"tables":{"medications":[{"id":42,"name":"Imported","dosage":"5mg","frequency":"DAILY","deviceType":"PEN","createdAt":2000}],"injection_logs":[],"symptom_entries":[],"weight_logs":[]}}"""

        val result = BackupCoordinator.importJson(context, backup, BackupCoordinator.ConflictStrategy.MERGE)

        assertTrue(result.isSuccess)
        val rows = database.medicationDao().getAllMedicationsList()
        assertEquals(2, rows.size)
        assertEquals("Imported", rows.first { it.id != 42L }.name)
        assertEquals("Humira", rows.first { it.id == 42L }.name)
    }

    @Test
    fun `merge import remaps foreign keys to the newly inserted parent ids`() = runTest {
        // Source-style backup: drug 5, medication 1 -> drug 5, log 2 -> med 1,
        // symptom 3 + weight 4 -> log 2. The target already holds an unrelated
        // medication (id 42); keeping the backup's ids would dangle or collide.
        database.medicationDao().insertMedication(medication())
        val backup = """{"schemaVersion":7,"tables":{
            "drugs":[{"id":5,"name":"Humira","genericName":"adalimumab"}],
            "medications":[{"id":1,"name":"Imported","dosage":"40mg","frequency":"WEEKLY","deviceType":"PEN","drugId":5}],
            "injection_logs":[{"id":2,"medicationId":1,"timestamp":2000,"site":"ABDOMEN_LEFT","dosageGiven":"40mg"}],
            "symptom_entries":[{"id":3,"timestamp":3000,"severity":5,"symptomName":"Flare","injectionLogId":2}],
            "weight_logs":[{"id":4,"timestamp":4000,"weight":180.5,"unit":"lbs","injectionLogId":2}]}}"""

        val result = BackupCoordinator.importJson(context, backup, BackupCoordinator.ConflictStrategy.MERGE)
        assertTrue(result.isSuccess)

        val importedDrug = database.drugDao().getAllDrugsList().single { it.name == "Humira" }
        val importedMed = database.medicationDao().getAllMedicationsList().single { it.name == "Imported" }
        assertNotEquals(42L, importedMed.id)
        // drugId points at the freshly imported drug, not the backup's id 5.
        assertEquals(importedDrug.id, importedMed.drugId)
        val importedLog = database.injectionLogDao().getAllInjectionLogsList().single()
        assertEquals(importedMed.id, importedLog.medicationId)
        val importedSymptom = database.symptomDao().getAllSymptomEntriesList().single()
        assertEquals(importedLog.id, importedSymptom.injectionLogId)
        val importedWeight = database.weightDao().getAllWeightLogsList().single()
        assertEquals(importedLog.id, importedWeight.injectionLogId)
    }

    @Test
    fun `merge import skips a log whose medication did not import`() = runTest {
        // A log referencing a medication absent from the backup cannot be attributed
        // safely: importing it with the stale id would misattribute it to whatever
        // medication happens to hold that id in the target. Skip it instead; the row
        // remains recoverable from the backup file.
        val backup = """{"schemaVersion":7,"tables":{
            "medications":[],
            "injection_logs":[{"id":2,"medicationId":1,"timestamp":2000,"site":"ABDOMEN_LEFT","dosageGiven":"40mg"}],
            "symptom_entries":[],"weight_logs":[]}}"""

        val result = BackupCoordinator.importJson(context, backup, BackupCoordinator.ConflictStrategy.MERGE)
        assertTrue(result.isSuccess)
        assertTrue(database.injectionLogDao().getAllInjectionLogsList().isEmpty())
    }

    @Test
    fun `raw pre-migration snapshot decodes back through importJson`() = runTest {
        // The migration safety backup must be restorable: exportRawTable writes
        // storage-aware JSON types (numbers, booleans, nested arrays), so importJson's
        // strict entity decode accepts it. Stringifying every value (the old behavior)
        // produced a file no import could read.
        seedRows()
        val raw = BackupCoordinator.backupBeforeMigration(context, 7).getOrThrow()

        database.medicationDao().deleteAllMedications()
        database.injectionLogDao().deleteAllInjectionLogs()
        database.symptomDao().deleteAllSymptomEntries()
        database.weightDao().deleteAllWeightLogs()

        val result = BackupCoordinator.importJson(context, raw.readText(), BackupCoordinator.ConflictStrategy.OVERWRITE)
        assertTrue(result.isSuccess)
        assertEquals(listOf(medication()), database.medicationDao().getAllMedicationsList())
        assertEquals(listOf(log()), database.injectionLogDao().getAllInjectionLogsList())
        assertEquals(listOf(symptom()), database.symptomDao().getAllSymptomEntriesList())
        assertEquals(listOf(weight()), database.weightDao().getAllWeightLogsList())
    }

    @Test
    fun `skip import does not overwrite a row with the same id`() = runTest {
        database.medicationDao().insertMedication(medication())
        val backup = """{"schemaVersion":6,"tables":{"medications":[{"id":42,"name":"Imported","dosage":"5mg","frequency":"DAILY","deviceType":"PEN","createdAt":2000}],"injection_logs":[],"symptom_entries":[],"weight_logs":[]}}"""

        val result = BackupCoordinator.importJson(context, backup, BackupCoordinator.ConflictStrategy.SKIP)

        assertTrue(result.isSuccess)
        val rows = database.medicationDao().getAllMedicationsList()
        assertEquals(1, rows.size)
        assertEquals("Humira", rows.single().name)
    }

    @Test
    fun `a malformed row aborts the import before any write`() = runTest {
        val backup = """{"schemaVersion":6,"tables":{"medications":[{"id":1,"name":"A","dosage":"x","frequency":"WEEKLY","deviceType":"PEN"}],"injection_logs":[{"id":1}],"symptom_entries":[],"weight_logs":[]}}"""

        val result = BackupCoordinator.importJson(context, backup, BackupCoordinator.ConflictStrategy.OVERWRITE)

        assertTrue(result.isFailure)
        assertTrue(database.medicationDao().getAllMedicationsList().isEmpty())
        assertTrue(database.injectionLogDao().getAllInjectionLogsList().isEmpty())
    }

    @Test
    fun `exportBackupFile writes a readable timestamped file`() = runTest {
        seedRows()
        val file = BackupCoordinator.exportBackupFile(context)

        assertTrue(file.exists())
        assertTrue(file.name.startsWith("bioshot_backup_"))
        assertTrue(file.name.endsWith(".json"))
        assertTrue(file.readText().contains("\"schemaVersion\":7"))
    }

    @Test
    fun `backupBeforeMigration fails clearly when no database file exists`() {
        assertFalse(context.getDatabasePath(BackupCoordinator.DB_NAME).exists())
        val result = BackupCoordinator.backupBeforeMigration(context, 3)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("No database file") == true)
    }

    private suspend fun seedRows() {
        database.medicationDao().insertMedication(medication())
        database.injectionLogDao().insertInjectionLog(log())
        database.symptomDao().insertSymptomEntry(symptom())
        database.weightDao().insertWeightLog(weight())
    }

    private fun medication() = MedicationEntity(
        id = 42L,
        name = "Humira",
        dosage = "40mg",
        frequency = ScheduleType.WEEKLY,
        customIntervalDays = 7,
        deviceType = DeviceType.PEN,
        notes = "note",
        createdAt = 1000L,
    )

    private fun log() = InjectionLogEntity(
        id = 7L,
        medicationId = 42L,
        timestamp = 2000L,
        site = InjectionSite.ABDOMEN_LEFT,
        dosageGiven = "40mg",
        lotNumber = "LOT-1",
        notes = "ok",
        painLevel = 2,
        sideEffects = listOf("nausea"),
    )

    private fun symptom() = SymptomEntryEntity(
        id = 9L,
        timestamp = 3000L,
        severity = 5,
        symptomName = "Flare",
        notes = "morning",
        tags = listOf("joint"),
    )

    private fun weight() = WeightLogEntity(
        id = 11L,
        timestamp = 4000L,
        weight = 180.5,
        unit = "lbs",
        bodyFatPercentage = 20.0,
        waistCm = 90.0,
        notes = "weigh-in",
    )
}
