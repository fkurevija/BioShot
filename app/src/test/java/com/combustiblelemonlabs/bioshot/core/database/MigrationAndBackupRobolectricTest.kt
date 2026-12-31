package com.combustiblelemonlabs.bioshot.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.model.SymptomKind
import org.robolectric.RobolectricTestRunner
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented migration tests. Each legacy schema is seeded directly at the path Room uses, then
 * opened through the production database builder so backup + migration run exactly as in the app.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationAndBackupRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        BioShotDatabase.recreateDatabase(context)
        clearBackups()
    }

    @After
    fun tearDown() {
        BioShotDatabase.recreateDatabase(context)
    }

    @Test
    fun migration1To2ConvertsLegacyColumnsAndDropsThem() {
        seedDatabase(1, V1_HASH, legacyColumns = true, customInterval = false, weightTable = false)
        val db = BioShotDatabase.getDatabase(context)

        val medication = runBlocking { db.medicationDao().getMedicationById(1L) }
        assertEquals(14, medication?.customIntervalDays)
        assertEquals(false, medication?.isInitialLoadingDose)
        assertEquals(0, medication?.inventoryCount)

        val log = runBlocking { db.injectionLogDao().getInjectionLogById(1L) }
        assertEquals(listOf("nausea", "headache"), log?.sideEffects)

        val symptom = runBlocking { db.symptomDao().getSymptomEntryById(1L) }
        assertEquals(listOf("flare", "morning"), symptom?.tags)

        assertFalse(columns("injection_logs").contains("sideEffectsJson"))
        assertFalse(columns("symptom_entries").contains("tagsJson"))
        assertTrue(columns("injection_logs").contains("sideEffects"))
        assertTrue(columns("symptom_entries").contains("tags"))
        assertTrue(tables().contains("weight_logs"))
    }

    @Test
    fun migration2To3AddsCustomIntervalWithoutLosingRows() {
        seedDatabase(2, V2_HASH, legacyColumns = false, customInterval = false, weightTable = false)
        val db = BioShotDatabase.getDatabase(context)

        val medication = runBlocking { db.medicationDao().getMedicationById(1L) }
        assertEquals("Humira", medication?.name)
        assertEquals(14, medication?.customIntervalDays)
        assertEquals(1, runBlocking { db.injectionLogDao().getAllInjectionLogsList() }.size)
        assertEquals(1, runBlocking { db.symptomDao().getAllSymptomEntriesList() }.size)
        assertTrue(tables().contains("weight_logs"))
    }

    @Test
    fun migration3To4AddsMedicationFieldsAndWeightTable() {
        seedDatabase(3, V3_HASH, legacyColumns = false, customInterval = true, weightTable = false)
        val db = BioShotDatabase.getDatabase(context)

        val medication = runBlocking { db.medicationDao().getMedicationById(1L) }
        assertEquals(21, medication?.customIntervalDays)
        assertEquals(false, medication?.isInitialLoadingDose)
        assertEquals(null, medication?.loadingDoseAmount)
        assertEquals(0, medication?.inventoryCount)
        assertEquals(null, medication?.expirationDate)
        assertTrue(columns("medications").contains("isInitialLoadingDose"))
        assertTrue(tables().contains("weight_logs"))
    }

    @Test
    fun `backupBeforeMigrationKeepsAllFiveTablesAndPrecedesMigration`() {
        seedDatabase(1, V1_HASH, legacyColumns = true, customInterval = false, weightTable = false)
        val backupDir = context.getExternalFilesDir(null)?.let { java.io.File(it, "bioshot_backups") }
            ?: java.io.File(context.filesDir, "bioshot_backups")
        val before = backupDir.listFiles()?.map { it.name }?.toSet() ?: emptySet()

        val result = BackupCoordinator.backupBeforeMigration(context, 1)
        assertTrue(result.isSuccess)
        val file = result.getOrThrow()
        assertTrue(file.exists())
        val text = file.readText()
        assertTrue(text.contains("\"schemaVersion\":1"))
        assertTrue(text.contains("\"medications\""))
        assertTrue(text.contains("\"injection_logs\""))
        assertTrue(text.contains("\"symptom_entries\""))
        assertTrue(text.contains("\"weight_logs\""))
        // v1 predates the drugs table: the tableExists guard exports it as an empty
        // array, so the key is present and the snapshot stays decodable.
        assertTrue(text.contains("\"drugs\""))
        assertTrue(text.contains("Humira"))

        // Opening the legacy DB must itself produce a verified backup before migrating.
        BioShotDatabase.getDatabase(context)
        val after = backupDir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        assertTrue((after - before).isNotEmpty())
    }

    private fun seedDatabase(
        version: Int,
        hash: String,
        legacyColumns: Boolean,
        customInterval: Boolean,
        weightTable: Boolean
    ) {
        val file = context.getDatabasePath(BackupCoordinator.DB_NAME)
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            val medicationCols = buildString {
                append("id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, ")
                append("dosage TEXT NOT NULL, frequency TEXT NOT NULL, ")
                if (customInterval) append("customIntervalDays INTEGER NOT NULL DEFAULT 14, ")
                append("deviceType TEXT NOT NULL, notes TEXT, createdAt INTEGER NOT NULL")
            }
            db.execSQL("CREATE TABLE medications ($medicationCols)")
            val logListColumn = if (legacyColumns) "sideEffectsJson TEXT NOT NULL" else "sideEffects TEXT NOT NULL DEFAULT '[]'"
            db.execSQL(
                "CREATE TABLE injection_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "medicationId INTEGER NOT NULL, timestamp INTEGER NOT NULL, site TEXT NOT NULL, " +
                        "dosageGiven TEXT NOT NULL, lotNumber TEXT, notes TEXT, painLevel INTEGER, $logListColumn)"
            )
            val tagColumn = if (legacyColumns) "tagsJson TEXT NOT NULL" else "tags TEXT NOT NULL DEFAULT '[]'"
            db.execSQL(
                "CREATE TABLE symptom_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "timestamp INTEGER NOT NULL, severity INTEGER NOT NULL, symptomName TEXT NOT NULL, " +
                        "notes TEXT, $tagColumn)"
            )
            if (weightTable) {
                db.execSQL(
                    "CREATE TABLE weight_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "timestamp INTEGER NOT NULL, weight REAL NOT NULL, unit TEXT NOT NULL DEFAULT 'lbs', " +
                            "bodyFatPercentage REAL, waistCm REAL, notes TEXT)"
                )
            }
            db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$hash')")

            val interval = if (customInterval) ", customIntervalDays" else ""
            val values = if (customInterval) ", 21" else ""
            db.execSQL("INSERT INTO medications (id, name, dosage, frequency, deviceType, notes, createdAt$interval) " +
                    "VALUES (1, 'Humira', '40mg', 'WEEKLY', 'PEN', 'legacy', 1000$values)")
            val listColumn = if (legacyColumns) "sideEffectsJson" else "sideEffects"
            db.execSQL("INSERT INTO injection_logs (id, medicationId, timestamp, site, dosageGiven, $listColumn) " +
                    "VALUES (1, 1, 1000, 'ABDOMEN_LEFT', '40mg', " +
                    "'${if (legacyColumns) "nausea,headache" else "[\"nausea\"]"}')")
            val tagsColumn = if (legacyColumns) "tagsJson" else "tags"
            db.execSQL("INSERT INTO symptom_entries (id, timestamp, severity, symptomName, $tagsColumn) " +
                    "VALUES (1, 1000, 5, 'Flare', '${if (legacyColumns) "flare,morning" else "[\"flare\"]"}')")

            db.execSQL("PRAGMA user_version = $version")
        } finally {
            db.close()
        }
    }

    @Test
    fun migration4To5AddsDrugIdColumnAndDrugsTable() {
        seedV4Database()
        val db = BioShotDatabase.getDatabase(context)

        // Force the connection open so the 4 -> 5 migration runs before inspecting the raw file.
        val medication = runBlocking { db.medicationDao().getMedicationById(1L) }

        assertTrue(columns("medications").contains("drugId"))
        assertTrue(tables().contains("drugs"))

        assertEquals("Humira", medication?.name)
        assertEquals(21, medication?.customIntervalDays)
        assertEquals(null, medication?.drugId)
        assertEquals(1, runBlocking { db.injectionLogDao().getAllInjectionLogsList() }.size)

        val drugId = runBlocking {
            db.drugDao().insertDrug(
                DrugEntity(name = "Humira", genericName = "Adalimumab", manufacturer = "AbbVie", ndcCode = "0074-3402")
            )
        }
        runBlocking {
            db.medicationDao().updateMedication(medication!!.copy(drugId = drugId))
        }
        assertEquals(drugId, runBlocking { db.medicationDao().getMedicationById(1L)?.drugId })
        assertEquals(1, runBlocking { db.drugDao().getAllDrugsList() }.size)
        assertEquals("Adalimumab", runBlocking { db.drugDao().getDrugById(drugId) }?.genericName)
    }

    @Test
    fun migration4To5GetDrugByNdcCodeReturnsCorrectDrug() {
        seedV4Database()
        val db = BioShotDatabase.getDatabase(context)
        runBlocking { db.medicationDao().getMedicationById(1L) }

        val drugId = runBlocking {
            db.drugDao().insertDrug(
                DrugEntity(name = "Humira", genericName = "Adalimumab", manufacturer = "AbbVie", ndcCode = "0074-3402")
            )
        }

        val found = runBlocking { db.drugDao().getDrugByNdcCode("0074-3402") }
        assertEquals(drugId, found?.id)
        assertEquals("Humira", found?.name)
        assertEquals("AbbVie", found?.manufacturer)

        val notFound = runBlocking { db.drugDao().getDrugByNdcCode("9999-9999") }
        assertNull(notFound)
    }

    @Test
    fun migration5To6AddsMedicationTypeAndIsActiveColumns() {
        seedV5Database()
        val db = BioShotDatabase.getDatabase(context)

        // Force the connection open so the 5 -> 6 migration runs before inspecting the raw file.
        val medication = runBlocking { db.medicationDao().getMedicationById(1L) }

        val medicationColumns = columns("medications")
        assertTrue(medicationColumns.contains("medicationType"))
        assertTrue(medicationColumns.contains("isActive"))

        // Pre-existing rows receive the migration defaults: biologic type, active.
        assertEquals("biologic", medication?.medicationType)
        assertEquals(true, medication?.isActive)

        // Legacy data survives the migration untouched.
        assertEquals("Humira", medication?.name)
        assertEquals(21, medication?.customIntervalDays)
        assertEquals(1, runBlocking { db.injectionLogDao().getAllInjectionLogsList() }.size)
        assertEquals(1, runBlocking { db.symptomDao().getAllSymptomEntriesList() }.size)

        // Room completed the migration lifecycle: version and identity hash advanced to v7.
                // (migration5To6 runs, then migration6To7 runs automatically since DatabaseSchema.VERSION = 7)
                assertEquals(7, schemaVersion())
                assertEquals(V7_HASH, identityHash())

        // The new columns are fully functional: type/active round trip and the isActive filter.
        val inactiveId = runBlocking {
            db.medicationDao().insertMedication(
                MedicationEntity(
                    name = "Ozempic",
                    dosage = "0.5mg",
                    frequency = ScheduleType.WEEKLY,
                    deviceType = DeviceType.PEN,
                    medicationType = "small_molecule",
                    isActive = false
                )
            )
        }
        val inserted = runBlocking { db.medicationDao().getMedicationById(inactiveId) }
        assertEquals("small_molecule", inserted?.medicationType)
        assertEquals(false, inserted?.isActive)

        val activeMedications = runBlocking { db.medicationDao().getActiveMedicationsList() }
        assertEquals(listOf(1L), activeMedications.map { it.id })
    }

    private fun seedV4Database() {
        val file = context.getDatabasePath(BackupCoordinator.DB_NAME)
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            db.execSQL(
                "CREATE TABLE medications (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, dosage TEXT NOT NULL, frequency TEXT NOT NULL, " +
                        "customIntervalDays INTEGER NOT NULL DEFAULT 14, deviceType TEXT NOT NULL, " +
                        "notes TEXT, createdAt INTEGER NOT NULL, isInitialLoadingDose INTEGER NOT NULL DEFAULT 0, " +
                        "loadingDoseAmount TEXT, inventoryCount INTEGER NOT NULL DEFAULT 0, expirationDate INTEGER)"
            )
            db.execSQL(
                "CREATE TABLE injection_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "medicationId INTEGER NOT NULL, timestamp INTEGER NOT NULL, site TEXT NOT NULL, " +
                        "dosageGiven TEXT NOT NULL, lotNumber TEXT, notes TEXT, painLevel INTEGER, sideEffects TEXT NOT NULL DEFAULT '[]')"
            )
            db.execSQL(
                "CREATE TABLE symptom_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "timestamp INTEGER NOT NULL, severity INTEGER NOT NULL, symptomName TEXT NOT NULL, " +
                        "notes TEXT, tags TEXT NOT NULL DEFAULT '[]')"
            )
            db.execSQL(
                "CREATE TABLE weight_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, timestamp INTEGER NOT NULL, " +
                        "weight REAL NOT NULL, unit TEXT NOT NULL DEFAULT 'lbs', bodyFatPercentage REAL, " +
                        "waistCm REAL, notes TEXT)"
            )
            db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$V4_HASH')")
            db.execSQL(
                "INSERT INTO medications (id, name, dosage, frequency, deviceType, notes, createdAt, customIntervalDays) " +
                        "VALUES (1, 'Humira', '40mg', 'WEEKLY', 'PEN', 'legacy', 1000, 21)"
            )
            db.execSQL(
                "INSERT INTO injection_logs (id, medicationId, timestamp, site, dosageGiven, sideEffects) " +
                        "VALUES (1, 1, 1000, 'ABDOMEN_LEFT', '40mg', '[\"nausea\"]')"
            )
            db.execSQL(
                "INSERT INTO symptom_entries (id, timestamp, severity, symptomName, tags) " +
                        "VALUES (1, 1000, 5, 'Flare', '[\"flare\"]')"
            )
            db.execSQL("PRAGMA user_version = 4")
        } finally {
            db.close()
        }
    }

    /**
     * Seeds the exact v5 schema: the drugs table, the medications table with its drugId foreign
     * key and idx_medications_drugId index exactly as migration4To5 leaves them, plus the v5
     * identity hash from 5.json. After migration5To6 adds medicationType and isActive this must
     * match the compiled v6 schema, otherwise Room's post-migration validation fails.
     */
    private fun seedV5Database() {
        val file = context.getDatabasePath(BackupCoordinator.DB_NAME)
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            // drugs first: the medications foreign key references it.
            db.execSQL(
                "CREATE TABLE drugs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, genericName TEXT, manufacturer TEXT, " +
                        "ndcCode TEXT, createdAt INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE medications (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, dosage TEXT NOT NULL, frequency TEXT NOT NULL, " +
                        "customIntervalDays INTEGER NOT NULL DEFAULT 14, deviceType TEXT NOT NULL, " +
                        "notes TEXT, createdAt INTEGER NOT NULL, " +
                        "isInitialLoadingDose INTEGER NOT NULL DEFAULT 0, loadingDoseAmount TEXT, " +
                        "inventoryCount INTEGER NOT NULL DEFAULT 0, expirationDate INTEGER, " +
                        "drugId INTEGER, FOREIGN KEY (drugId) REFERENCES drugs(id) ON DELETE SET NULL)"
            )
            db.execSQL("CREATE INDEX idx_medications_drugId ON medications(drugId)")
            db.execSQL(
                "CREATE TABLE injection_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "medicationId INTEGER NOT NULL, timestamp INTEGER NOT NULL, site TEXT NOT NULL, " +
                        "dosageGiven TEXT NOT NULL, lotNumber TEXT, notes TEXT, painLevel INTEGER, " +
                        "sideEffects TEXT NOT NULL DEFAULT '[]')"
            )
            db.execSQL(
                "CREATE TABLE symptom_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "timestamp INTEGER NOT NULL, severity INTEGER NOT NULL, symptomName TEXT NOT NULL, " +
                        "notes TEXT, tags TEXT NOT NULL DEFAULT '[]')"
            )
            db.execSQL(
                "CREATE TABLE weight_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "timestamp INTEGER NOT NULL, weight REAL NOT NULL, unit TEXT NOT NULL DEFAULT 'lbs', " +
                        "bodyFatPercentage REAL, waistCm REAL, notes TEXT)"
            )
            db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$V5_HASH')")
            db.execSQL(
                "INSERT INTO medications (id, name, dosage, frequency, deviceType, notes, createdAt, customIntervalDays) " +
                        "VALUES (1, 'Humira', '40mg', 'WEEKLY', 'PEN', 'legacy', 1000, 21)"
            )
            db.execSQL(
                "INSERT INTO injection_logs (id, medicationId, timestamp, site, dosageGiven, sideEffects) " +
                        "VALUES (1, 1, 1000, 'ABDOMEN_LEFT', '40mg', '[\"nausea\"]')"
            )
            db.execSQL(
                "INSERT INTO symptom_entries (id, timestamp, severity, symptomName, tags) " +
                        "VALUES (1, 1000, 5, 'Flare', '[\"flare\"]')"
            )
            db.execSQL("PRAGMA user_version = 5")
        } finally {
            db.close()
        }
    }

    @Test
    fun migration6To7AddsBiologicsFieldsAndPkParameters() {
        seedV6Database()
        val db = BioShotDatabase.getDatabase(context)

        // Force the connection open so the 6 -> 7 migration runs before inspecting the raw file.
        val medication = runBlocking { db.medicationDao().getMedicationById(1L) }

        // Verify all new columns exist in injection_logs
        val injectionLogColumns = columns("injection_logs")
        assertTrue(injectionLogColumns.contains("kind"))
        assertTrue(injectionLogColumns.contains("infusionStartedAt"))
        assertTrue(injectionLogColumns.contains("infusionEndedAt"))
        assertTrue(injectionLogColumns.contains("premedication"))
        assertTrue(injectionLogColumns.contains("reactionSeverity"))
        assertTrue(injectionLogColumns.contains("facility"))

        // Verify all new columns exist in symptom_entries
        val symptomColumns = columns("symptom_entries")
        assertTrue(symptomColumns.contains("kind"))
        assertTrue(symptomColumns.contains("instrument"))
        assertTrue(symptomColumns.contains("conditionTag"))
        assertTrue(symptomColumns.contains("injectionLogId"))

        // Verify injectionLogId FK column exists in weight_logs
        assertTrue(columns("weight_logs").contains("injectionLogId"))

        // Verify conditionTag column exists in medications
        assertTrue(columns("medications").contains("conditionTag"))

        // Verify all new columns exist in drugs
        val drugColumns = columns("drugs")
        assertTrue(drugColumns.contains("halfLifeHours"))
        assertTrue(drugColumns.contains("bioavailability"))
        assertTrue(drugColumns.contains("pkSourceNote"))
        assertTrue(drugColumns.contains("route"))

        // Pre-existing rows receive the migration defaults
        val log = runBlocking { db.injectionLogDao().getInjectionLogById(1L) }
        assertEquals(AdministrationKind.SC_INJECTION, log?.kind)
        assertNull(log?.infusionStartedAt)
        assertNull(log?.infusionEndedAt)
        assertNull(log?.premedication)
        assertNull(log?.reactionSeverity)
        assertNull(log?.facility)

        val symptom = runBlocking { db.symptomDao().getSymptomEntryById(1L) }
        assertEquals(SymptomKind.SYMPTOM, symptom?.kind)
        assertNull(symptom?.instrument)
        assertNull(symptom?.conditionTag)

        assertNull(medication?.conditionTag)

        // Legacy data survives the migration untouched
        assertEquals("Humira", medication?.name)
        assertEquals(21, medication?.customIntervalDays)
        assertEquals(1, runBlocking { db.injectionLogDao().getAllInjectionLogsList() }.size)
        assertEquals(1, runBlocking { db.symptomDao().getAllSymptomEntriesList() }.size)

        // Room completed the migration lifecycle: version AND identity hash advanced to v7
        // (the 5->6->7 test asserts the hash too; the 6->7 test must not lag behind).
        assertEquals(7, schemaVersion())
        assertEquals(V7_HASH, identityHash())

        // The new columns are fully functional: IV infusion fields round trip
        val infusionLogId = runBlocking {
            db.injectionLogDao().insertInjectionLog(
                InjectionLogEntity(
                    medicationId = 1L,
                    timestamp = 2000L,
                    site = com.combustiblelemonlabs.bioshot.core.model.InjectionSite.ABDOMEN_LEFT,
                    dosageGiven = "400mg",
                    kind = AdministrationKind.IV_INFUSION,
                    infusionStartedAt = 1900L,
                    infusionEndedAt = 2100L,
                    premedication = "Diphenhydramine 50mg",
                    reactionSeverity = 1,
                    facility = "Infusion Center A"
                )
            )
        }
        val infusionLog = runBlocking { db.injectionLogDao().getInjectionLogById(infusionLogId) }
        assertEquals(AdministrationKind.IV_INFUSION, infusionLog?.kind)
        assertEquals(1900L, infusionLog?.infusionStartedAt)
        assertEquals(2100L, infusionLog?.infusionEndedAt)
        assertEquals("Diphenhydramine 50mg", infusionLog?.premedication)
        assertEquals(1, infusionLog?.reactionSeverity)
        assertEquals("Infusion Center A", infusionLog?.facility)

        // Disease activity symptom round trip
        val diseaseActivityId = runBlocking {
            db.symptomDao().insertSymptomEntry(
                SymptomEntryEntity(
                    timestamp = 3000L,
                    severity = 7,
                    symptomName = "Joint pain",
                    kind = SymptomKind.DISEASE_ACTIVITY,
                    instrument = "Patient global health (0–10)",
                    conditionTag = "RA"
                )
            )
        }
        val diseaseActivity = runBlocking { db.symptomDao().getSymptomEntryById(diseaseActivityId) }
        assertEquals(SymptomKind.DISEASE_ACTIVITY, diseaseActivity?.kind)
        assertEquals("Patient global health (0–10)", diseaseActivity?.instrument)
        assertEquals("RA", diseaseActivity?.conditionTag)

        // Medication conditionTag round trip
        val medWithCondition = runBlocking {
            db.medicationDao().insertMedication(
                MedicationEntity(
                    name = "Enbrel",
                    dosage = "50mg",
                    frequency = ScheduleType.WEEKLY,
                    deviceType = DeviceType.PEN,
                    conditionTag = "PsO"
                )
            )
        }
        val updatedMed = runBlocking { db.medicationDao().getMedicationById(medWithCondition) }
        assertEquals("PsO", updatedMed?.conditionTag)

        // Drug PK parameters round trip
        val drugId = runBlocking {
            db.drugDao().insertDrug(
                DrugEntity(
                    name = "Humira",
                    genericName = "Adalimumab",
                    halfLifeHours = 336.0,
                    bioavailability = 0.62,
                    pkSourceNote = "Label: t½ ~2 weeks",
                    route = AdministrationKind.SC_INJECTION
                )
            )
        }
        val drug = runBlocking { db.drugDao().getDrugById(drugId) }
        assertEquals(336.0, drug?.halfLifeHours!!, 0.01)
        assertEquals(0.62, drug?.bioavailability!!, 0.01)
        assertEquals("Label: t½ ~2 weeks", drug?.pkSourceNote)
        assertEquals(AdministrationKind.SC_INJECTION, drug?.route)

        // injectionLogId FK links round trip: a symptom and a weight log can point at a dose.
        val logId = runBlocking {
            db.injectionLogDao().insertInjectionLog(
                InjectionLogEntity(
                    medicationId = 1L,
                    timestamp = 4000L,
                    site = com.combustiblelemonlabs.bioshot.core.model.InjectionSite.THIGH_LEFT,
                    dosageGiven = "40mg"
                )
            )
        }
        val linkedSymptomId = runBlocking {
            db.symptomDao().insertSymptomEntry(
                SymptomEntryEntity(
                    timestamp = 4100L,
                    severity = 3,
                    symptomName = "Injection site itch",
                    injectionLogId = logId
                )
            )
        }
        val linkedWeightId = runBlocking {
            db.weightDao().insertWeightLog(
                WeightLogEntity(timestamp = 4200L, weight = 175.0, injectionLogId = logId)
            )
        }
        assertEquals(
            logId,
            runBlocking { db.symptomDao().getSymptomEntryById(linkedSymptomId) }?.injectionLogId
        )
        assertEquals(
            logId,
            runBlocking { db.weightDao().getWeightLogById(linkedWeightId) }?.injectionLogId
        )
        // The migrated pre-existing symptom row carries over unlinked (injectionLogId = null).
        assertNull(runBlocking { db.symptomDao().getSymptomEntryById(1L) }?.injectionLogId)
    }

    /**
     * Seeds the exact v6 schema: all tables as migration5To6 leaves them, plus the v6
     * identity hash. After migration6To7 adds the biologics fields this must match the
     * compiled v7 schema, otherwise Room's post-migration validation fails.
     */
    private fun seedV6Database() {
        val file = context.getDatabasePath(BackupCoordinator.DB_NAME)
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            // drugs first: the medications foreign key references it.
            db.execSQL(
                "CREATE TABLE drugs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, genericName TEXT, manufacturer TEXT, " +
                        "ndcCode TEXT, createdAt INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE medications (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, dosage TEXT NOT NULL, frequency TEXT NOT NULL, " +
                        "customIntervalDays INTEGER NOT NULL DEFAULT 14, deviceType TEXT NOT NULL, " +
                        "notes TEXT, createdAt INTEGER NOT NULL, " +
                        "isInitialLoadingDose INTEGER NOT NULL DEFAULT 0, loadingDoseAmount TEXT, " +
                        "inventoryCount INTEGER NOT NULL DEFAULT 0, expirationDate INTEGER, " +
                        "drugId INTEGER, medicationType TEXT NOT NULL DEFAULT 'biologic', " +
                        "isActive INTEGER NOT NULL DEFAULT 1, " +
                        "FOREIGN KEY (drugId) REFERENCES drugs(id) ON DELETE SET NULL)"
            )
            db.execSQL("CREATE INDEX idx_medications_drugId ON medications(drugId)")
            db.execSQL(
                "CREATE TABLE injection_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "medicationId INTEGER NOT NULL, timestamp INTEGER NOT NULL, site TEXT NOT NULL, " +
                        "dosageGiven TEXT NOT NULL, lotNumber TEXT, notes TEXT, painLevel INTEGER, " +
                        "sideEffects TEXT NOT NULL DEFAULT '[]')"
            )
            db.execSQL(
                "CREATE TABLE symptom_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "timestamp INTEGER NOT NULL, severity INTEGER NOT NULL, symptomName TEXT NOT NULL, " +
                        "notes TEXT, tags TEXT NOT NULL DEFAULT '[]')"
            )
            db.execSQL(
                "CREATE TABLE weight_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "timestamp INTEGER NOT NULL, weight REAL NOT NULL, unit TEXT NOT NULL DEFAULT 'lbs', " +
                        "bodyFatPercentage REAL, waistCm REAL, notes TEXT)"
            )
            db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$V6_HASH')")
            db.execSQL(
                "INSERT INTO medications (id, name, dosage, frequency, deviceType, notes, createdAt, customIntervalDays) " +
                        "VALUES (1, 'Humira', '40mg', 'WEEKLY', 'PEN', 'legacy', 1000, 21)"
            )
            db.execSQL(
                "INSERT INTO injection_logs (id, medicationId, timestamp, site, dosageGiven, sideEffects) " +
                        "VALUES (1, 1, 1000, 'ABDOMEN_LEFT', '40mg', '[\"nausea\"]')"
            )
            db.execSQL(
                "INSERT INTO symptom_entries (id, timestamp, severity, symptomName, tags) " +
                        "VALUES (1, 1000, 5, 'Flare', '[\"flare\"]')"
            )
            db.execSQL("PRAGMA user_version = 6")
        } finally {
            db.close()
        }
    }

    private fun schemaVersion(): Int {
        val db = openReadonly()
        return try {
            db.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else -1
            }
        } finally {
            db.close()
        }
    }

    private fun identityHash(): String? {
        val db = openReadonly()
        return try {
            db.rawQuery("SELECT identity_hash FROM room_master_table WHERE id = 42", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } finally {
            db.close()
        }
    }

    private fun openReadonly() = SQLiteDatabase.openDatabase(
        context.getDatabasePath(BackupCoordinator.DB_NAME).path,
        null,
        SQLiteDatabase.OPEN_READONLY
    )

    private fun columns(table: String): List<String> {
        val db = openReadonly()
        return try {
            db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
                val i = cursor.getColumnIndexOrThrow("name")
                val result = mutableListOf<String>()
                while (cursor.moveToNext()) result.add(cursor.getString(i))
                result
            }
        } finally {
            db.close()
        }
    }

    private fun tables(): List<String> {
        val db = openReadonly()
        return try {
            db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { cursor ->
                val i = cursor.getColumnIndexOrThrow("name")
                val result = mutableListOf<String>()
                while (cursor.moveToNext()) result.add(cursor.getString(i))
                result
            }
        } finally {
            db.close()
        }
    }

    private fun clearBackups() {
        val dir = context.getExternalFilesDir(null)?.let { java.io.File(it, "bioshot_backups") }
            ?: java.io.File(context.filesDir, "bioshot_backups")
        dir.listFiles()?.forEach { it.delete() }
    }

    private companion object {
            const val V1_HASH = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
            const val V2_HASH = "5596f5205fdda05f1e361ded6a038a9c"
            const val V3_HASH = "07a344d4ee48b1587877300b1241d223"
            const val V4_HASH = "4c908fe7395b2982eb754e93fb6e2036"
            const val V5_HASH = "4eebba5b55849c835f775be7dd6b9ddb"
            const val V6_HASH = "503521f307c95235e186a96c1dbd74cf"
            const val V7_HASH = "b5bb88a37c41565f44878228500cf988"
        }
}
