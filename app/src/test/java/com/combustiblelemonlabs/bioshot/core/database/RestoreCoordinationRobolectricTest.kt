package com.combustiblelemonlabs.bioshot.core.database

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/** A settings-store failure must roll the database back and surface the rollback state. */
@RunWith(RobolectricTestRunner::class)
class RestoreCoordinationRobolectricTest {
    private class FailingSettingsStore(
        private val failEveryImport: Boolean = false,
    ) : SettingsSnapshotStore {
        val imports = mutableListOf<JsonObject>()

        override suspend fun exportSettingsJson(): JsonObject = buildJsonObject {
            put("forceDark", JsonPrimitive(true))
        }

        override suspend fun importSettingsJson(settings: JsonObject) {
            imports += settings
            if (failEveryImport || imports.size == 1) throw IOException("settings write failed")
        }
    }

    private lateinit var context: Context
    private lateinit var database: BioShotDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        BioShotDatabase.recreateDatabase(context)
        runBlocking { SettingsRepositoryRobolectricTest.clearDataStore(context) }
        database = BioShotDatabase.getDatabase(context)
    }

    @After
    fun tearDown() {
        BioShotDatabase.recreateDatabase(context)
    }

    @Test
    fun `settings failure rolls back the room writes performed by the same restore`() = runBlocking {
        database.medicationDao().insertMedication(medication("Humira"))
        val backup = """{"schemaVersion":4,"tables":{"medications":[{"id":77,"name":"Imported","dosage":"5mg","frequency":"DAILY","deviceType":"PEN","createdAt":2000}],"injection_logs":[],"symptom_entries":[],"weight_logs":[]},"settings":{"forceDark":false}}"""
        val failingStore = FailingSettingsStore()

        val result = BackupCoordinator.importJson(
            context, backup, BackupCoordinator.ConflictStrategy.OVERWRITE, failingStore,
        )

        assertTrue(result.isFailure)
        val rows = database.medicationDao().getAllMedicationsList()
        assertEquals(1, rows.size)
        assertEquals("Humira", rows.single().name)
        assertEquals(2, failingStore.imports.size)
        assertTrue(result.exceptionOrNull() is BackupCoordinator.RestoreRollbackException)
    }

    @Test
    fun `a failing settings rollback is surfaced as a suppressed failure`() = runBlocking {
        val backup = """{"schemaVersion":4,"tables":{"medications":[],"injection_logs":[],"symptom_entries":[],"weight_logs":[]},"settings":{"forceDark":false}}"""
        val failingStore = FailingSettingsStore(failEveryImport = true)

        val result = BackupCoordinator.importJson(
            context, backup, BackupCoordinator.ConflictStrategy.OVERWRITE, failingStore,
        )

        assertTrue(result.isFailure)
        val failure = result.exceptionOrNull()!!
        assertTrue(failure.suppressed.isNotEmpty())
        assertTrue(failure.suppressed.any { it.message?.contains("settings write failed") == true })
    }

    private fun medication(name: String) = MedicationEntity(
        name = name,
        dosage = "40mg",
        frequency = ScheduleType.WEEKLY,
        deviceType = DeviceType.PEN,
    )
}
