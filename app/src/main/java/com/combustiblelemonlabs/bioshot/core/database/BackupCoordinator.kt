package com.combustiblelemonlabs.bioshot.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Single entry point for full backups and restores of the five Room tables plus DataStore settings.
 * Backup files written before a migration use the raw on-disk database so they can be produced
 * before Room opens (and possibly migrates) it.
 */
object BackupCoordinator {

    const val DB_NAME = "bioshot_database"
    const val SCHEMA_VERSION = DatabaseSchema.VERSION

    enum class ConflictStrategy { OVERWRITE, MERGE, SKIP }

    private const val BACKUP_DIR = "bioshot_backups"
    private val json = Json { ignoreUnknownKeys = true }

    /** Full, versioned JSON snapshot of all Room tables and app settings. */
    suspend fun exportJson(context: Context): String {
        val db = BioShotDatabase.getDatabase(context)
        val settings = SettingsRepository(context).exportSettingsJson()
        return json.encodeToString(buildJsonObject {
            put("schemaVersion", JsonPrimitive(SCHEMA_VERSION))
            put("timestamp", JsonPrimitive(System.currentTimeMillis()))
            put("tables", buildJsonObject {
                put("medications", json.encodeToJsonElement(db.medicationDao().getAllMedicationsList()))
                put("injection_logs", json.encodeToJsonElement(db.injectionLogDao().getAllInjectionLogsList()))
                put("symptom_entries", json.encodeToJsonElement(db.symptomDao().getAllSymptomEntriesList()))
                put("weight_logs", json.encodeToJsonElement(db.weightDao().getAllWeightLogsList()))
                put("drugs", json.encodeToJsonElement(db.drugDao().getAllDrugsList()))
            })
            put("settings", settings)
        })
    }

    /** Writes [exportJson] to a timestamped file in the app's backup directory. */
    suspend fun exportBackupFile(context: Context): File {
        val file = File(backupDir(context), "bioshot_backup_${System.currentTimeMillis()}.json")
        file.writeText(exportJson(context))
        return file
    }

    /**
     * Raw pre-migration snapshot. Errors are returned rather than swallowed so callers can refuse
     * to migrate when a backup could not be verified. Tables absent in an older schema are exported
     * as empty arrays; weight_logs is always present in the snapshot.
     */
    fun backupBeforeMigration(context: Context, fromVersion: Int): Result<File> = runCatching {
        val dbFile = context.getDatabasePath(DB_NAME)
        require(dbFile.exists()) { "No database file at ${dbFile.absolutePath}" }
        val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val tables = buildJsonObject {
                put("medications", exportRawTable(db, "medications"))
                put("injection_logs", exportRawTable(db, "injection_logs"))
                put("symptom_entries", exportRawTable(db, "symptom_entries"))
                put("weight_logs", if (tableExists(db, "weight_logs")) exportRawTable(db, "weight_logs") else buildJsonArray { })
                put("drugs", if (tableExists(db, "drugs")) exportRawTable(db, "drugs") else buildJsonArray { })
            }
            val backup = buildJsonObject {
                put("schemaVersion", JsonPrimitive(fromVersion))
                put("timestamp", JsonPrimitive(System.currentTimeMillis()))
                put("tables", tables)
            }
            val file = File(backupDir(context), "bioshot_backup_v${fromVersion}_${System.currentTimeMillis()}.json")
            file.writeText(json.encodeToString(backup))
            file
        } finally {
            db.close()
        }
    }

    /**
     * Validates and restores a backup. Every row is decoded before any write, and all database
     * writes happen in one Room transaction.
     */
    class RestoreRollbackException(message: String, cause: Throwable) : Exception(message, cause)

    /**
     * Restores the Room tables and the settings store as one coordinated operation. Both stores are
     * snapshotted first; if either write fails, both are rolled back and rollback failures are
     * attached as suppressed exceptions so the caller never sees a half-restored app.
     */
    suspend fun importJson(
        context: Context,
        json: String,
        strategy: ConflictStrategy,
        settingsStore: SettingsSnapshotStore? = null,
    ): Result<Unit> = runCatching {
        val root = this@BackupCoordinator.json.parseToJsonElement(json).jsonObject
        val version = root["schemaVersion"]?.jsonPrimitive?.int
            ?: throw IllegalArgumentException("Backup has no schemaVersion")
        require(version <= SCHEMA_VERSION) {
            "Backup schemaVersion $version is newer than app version $SCHEMA_VERSION; please update the app"
        }
        val tables = root["tables"]?.jsonObject
            ?: throw IllegalArgumentException("Backup has no tables object")

        // Decode everything up front: a malformed row must leave both stores untouched.
        val medications = decodeRows<MedicationEntity>(tables, "medications")
        val logs = decodeRows<InjectionLogEntity>(tables, "injection_logs")
        val symptoms = decodeRows<SymptomEntryEntity>(tables, "symptom_entries")
        val weights = decodeRows<WeightLogEntity>(tables, "weight_logs")
        val drugs = decodeRows<DrugEntity>(tables, "drugs")
        val settings = root["settings"]?.jsonObject ?: buildJsonObject { }

        val db = BioShotDatabase.getDatabase(context)
        val settingsRepository = settingsStore ?: SettingsRepository(context)
        val previousTables = captureTables(db)
        val previousSettings = settingsRepository.exportSettingsJson()
        try {
            db.withTransaction {
                applyTables(db, strategy, medications, logs, symptoms, weights, drugs)
            }
            settingsRepository.importSettingsJson(settings)
        } catch (failure: Throwable) {
            val rollbackErrors = mutableListOf<Throwable>()
            runCatching { db.withTransaction { previousTables.restoreInto(db) } }
                .onFailure { rollbackErrors += it }
            runCatching { settingsRepository.importSettingsJson(previousSettings) }
                .onFailure { rollbackErrors += it }
            val error = RestoreRollbackException(
                "Restore failed; the database and settings were both rolled back", failure,
            )
            rollbackErrors.forEach(error::addSuppressed)
            throw error
        }
        Unit
    }

    private data class TableSnapshot(
        val medications: List<MedicationEntity>,
        val logs: List<InjectionLogEntity>,
        val symptoms: List<SymptomEntryEntity>,
        val weights: List<WeightLogEntity>,
        val drugs: List<DrugEntity>,
    )

    private suspend fun captureTables(db: BioShotDatabase) = TableSnapshot(
        medications = db.medicationDao().getAllMedicationsList(),
        logs = db.injectionLogDao().getAllInjectionLogsList(),
        symptoms = db.symptomDao().getAllSymptomEntriesList(),
        weights = db.weightDao().getAllWeightLogsList(),
        drugs = db.drugDao().getAllDrugsList(),
    )

    private suspend fun TableSnapshot.restoreInto(db: BioShotDatabase) {
        db.medicationDao().deleteAllMedications()
        db.injectionLogDao().deleteAllInjectionLogs()
        db.symptomDao().deleteAllSymptomEntries()
        db.weightDao().deleteAllWeightLogs()
        db.drugDao().deleteAllDrugs()
        medications.forEach { db.medicationDao().insertMedication(it) }
        logs.forEach { db.injectionLogDao().insertInjectionLog(it) }
        symptoms.forEach { db.symptomDao().insertSymptomEntry(it) }
        weights.forEach { db.weightDao().insertWeightLog(it) }
        drugs.forEach { db.drugDao().insertDrug(it) }
    }

    private suspend fun applyTables(
        db: BioShotDatabase,
        strategy: ConflictStrategy,
        medications: List<MedicationEntity>,
        logs: List<InjectionLogEntity>,
        symptoms: List<SymptomEntryEntity>,
        weights: List<WeightLogEntity>,
        drugs: List<DrugEntity>,
    ) {
        when (strategy) {
            ConflictStrategy.OVERWRITE -> {
                db.medicationDao().deleteAllMedications()
                db.injectionLogDao().deleteAllInjectionLogs()
                db.symptomDao().deleteAllSymptomEntries()
                db.weightDao().deleteAllWeightLogs()
                db.drugDao().deleteAllDrugs()
                medications.forEach { db.medicationDao().insertMedication(it) }
                logs.forEach { db.injectionLogDao().insertInjectionLog(it) }
                symptoms.forEach { db.symptomDao().insertSymptomEntry(it) }
                weights.forEach { db.weightDao().insertWeightLog(it) }
                drugs.forEach { db.drugDao().insertDrug(it) }
            }
            ConflictStrategy.MERGE -> {
                medications.forEach { db.medicationDao().insertMedication(it.copy(id = 0L)) }
                logs.forEach { db.injectionLogDao().insertInjectionLog(it.copy(id = 0L)) }
                symptoms.forEach { db.symptomDao().insertSymptomEntry(it.copy(id = 0L)) }
                weights.forEach { db.weightDao().insertWeightLog(it.copy(id = 0L)) }
                drugs.forEach { db.drugDao().insertDrug(it.copy(id = 0L)) }
            }
            ConflictStrategy.SKIP -> {
                medications.forEach {
                    if (db.medicationDao().getMedicationById(it.id) == null) {
                        db.medicationDao().insertMedication(it)
                    }
                }
                logs.forEach {
                    if (db.injectionLogDao().getInjectionLogById(it.id) == null) {
                        db.injectionLogDao().insertInjectionLog(it)
                    }
                }
                symptoms.forEach {
                    if (db.symptomDao().getSymptomEntryById(it.id) == null) {
                        db.symptomDao().insertSymptomEntry(it)
                    }
                }
                weights.forEach {
                    if (db.weightDao().getWeightLogById(it.id) == null) {
                        db.weightDao().insertWeightLog(it)
                    }
                }
                drugs.forEach {
                    if (db.drugDao().getDrugById(it.id) == null) {
                        db.drugDao().insertDrug(it)
                    }
                }
            }
        }
    }

    private inline fun <reified T> decodeRows(tables: JsonObject, name: String): List<T> {
        val rows = tables[name]?.jsonArray ?: buildJsonArray { }
        return rows.map { json.decodeFromJsonElement<T>(it) }
    }

    private fun backupDir(context: Context): File {
        val dir = context.getExternalFilesDir(null)?.let { File(it, BACKUP_DIR) }
            ?: File(context.filesDir, BACKUP_DIR)
        dir.mkdirs()
        return dir
    }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean {
        db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(table)
        ).use { return it.moveToFirst() }
    }

    private fun exportRawTable(db: SQLiteDatabase, table: String): JsonArray = buildJsonArray {
        if (!tableExists(db, table)) return@buildJsonArray
        db.query(table, null, null, null, null, null, null).use { cursor ->
            while (cursor.moveToNext()) {
                add(buildJsonObject {
                    for (i in 0 until cursor.columnCount) {
                        if (!cursor.isNull(i)) {
                            put(cursor.getColumnName(i), JsonPrimitive(cursor.getString(i)))
                        }
                    }
                })
            }
        }
    }
}
