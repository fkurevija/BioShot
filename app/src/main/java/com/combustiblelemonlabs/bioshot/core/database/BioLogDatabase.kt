package com.combustiblelemonlabs.bioshot.core.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.Json

@Database(
    entities = [
        MedicationEntity::class,
        InjectionLogEntity::class,
        SymptomEntryEntity::class,
        WeightLogEntity::class,
        DrugEntity::class
    ],
    version = DatabaseSchema.VERSION,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class BioShotDatabase : RoomDatabase() {

    abstract fun medicationDao(): MedicationDao
    abstract fun injectionLogDao(): InjectionLogDao
    abstract fun symptomDao(): SymptomDao
    abstract fun weightDao(): WeightDao
    abstract fun drugDao(): DrugDao

    companion object {
        /**
         * Sentinel [dbName]: [buildDatabase] returns a fresh in-memory database instead of a
         * file. Tests use it to sidestep Robolectric file-open failures (SQLITE_CANTOPEN).
         *
         * TEST-ONLY hook — the sentinel branch deliberately skips migrations and the migration
         * backup gate, so a production caller passing this name would silently get an ephemeral
         * unmigrated database. Production code must always use [BackupCoordinator.DB_NAME].
         */
        const val TEST_IN_MEMORY_DB = "bioshot-test-in-memory"

        @Volatile
        private var INSTANCE: BioShotDatabase? = null

        fun getDatabase(context: Context, dbName: String = BackupCoordinator.DB_NAME): BioShotDatabase {
            if (dbName == BackupCoordinator.DB_NAME) {
                return INSTANCE ?: synchronized(this) {
                    INSTANCE ?: buildDatabase(context.applicationContext, dbName).also { INSTANCE = it }
                }
            }
            // Per-test isolated database: not cached as the production singleton.
            return buildDatabase(context.applicationContext, dbName)
        }

        private fun buildDatabase(context: Context, dbName: String): BioShotDatabase {
            try {
                if (dbName == TEST_IN_MEMORY_DB) {
                    // In-memory: no file on disk, so no SQLITE_CANTOPEN file-open under Robolectric.
                    return Room.inMemoryDatabaseBuilder(context, BioShotDatabase::class.java).build()
                }
                // A verified backup is a precondition for migration, not a best-effort side effect.
                // Any version mismatch (not just an upgrade) gets a snapshot first: a device whose
                // database sits AHEAD of this build (downgrade from a sideloaded future version)
                // cannot be opened by Room at all, and the snapshot is the only recovery path.
                val currentVersion = getExistingDatabaseVersion(context, dbName)
                if (currentVersion > 0 && currentVersion != DatabaseSchema.VERSION) {
                    BackupCoordinator.backupBeforeMigration(context, currentVersion).getOrThrow()
                }
                return Room.databaseBuilder(
                    context,
                    BioShotDatabase::class.java,
                    dbName
                )
                    .addMigrations(migration1To2, migration2To3, migration3To4, migration4To5, migration5To6, migration6To7)
                    .build()
            } catch (e: Exception) {
                // Never delete the database here: a failed migration must leave user data in place
                // with its pre-migration backup available for manual recovery.
                throw DatabaseMigrationException(
                    "Database migration failed. Your data and its pre-migration backup have " +
                            "been kept in the app's files directory under bioshot_backups/.",
                    e
                )
            }
        }

        private fun getExistingDatabaseVersion(context: Context, dbName: String): Int {
            // Room writes to context.getDatabasePath, not filesDir. Probing the wrong path silently
            // reported version 0 and skipped the safety backup.
            val dbFile = context.getDatabasePath(dbName)
            if (!dbFile.exists()) return 0
            val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
            return try {
                db.rawQuery("PRAGMA user_version", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getInt(0) else 0
                }
            } finally {
                db.close()
            }
        }

        /** Explicitly drops the database file. Only called after user confirmation via resetDatabase. */
        fun recreateDatabase(context: Context) {
            INSTANCE?.close()
            INSTANCE = null
            deleteDatabaseFiles(context, BackupCoordinator.DB_NAME)
        }

        /**
         * Drops a per-test isolated database file. Tests call this instead of [recreateDatabase]
         * so each test gets its own DB file and never races another test's Room IO threads on
         * SQLiteCantOpenDatabaseException (code 14).
         */
        fun recreateTestDatabase(context: Context, dbName: String) {
            deleteDatabaseFiles(context, dbName)
        }

        private fun deleteDatabaseFiles(context: Context, dbName: String) {
            val dbFile = context.getDatabasePath(dbName)
            val parent = dbFile.parentFile ?: return
            parent.mkdirs()
            val files = listOf(
                dbFile,
                context.getDatabasePath("${dbName}-wal"),
                context.getDatabasePath("${dbName}-shm")
            )
            files.forEach { it.delete() }
            val deadline = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < deadline && files.any { it.exists() }) {
                Thread.sleep(10)
                files.forEach { it.delete() }
            }
        }

        private val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Real v1 databases may carry the old comma-separated columns. Decode them and
                // remove the legacy columns so the resulting schema matches the exported v2 schema.
                db.execSQL("ALTER TABLE injection_logs ADD COLUMN sideEffects TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE symptom_entries ADD COLUMN tags TEXT NOT NULL DEFAULT '[]'")

                convertLegacyColumn(db, "injection_logs", "sideEffectsJson", "sideEffects")
                convertLegacyColumn(db, "symptom_entries", "tagsJson", "tags")
            }
        }

        private val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medications ADD COLUMN customIntervalDays INTEGER NOT NULL DEFAULT 14")
            }
        }

        private val migration3To4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medications ADD COLUMN isInitialLoadingDose INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE medications ADD COLUMN loadingDoseAmount TEXT")
                db.execSQL("ALTER TABLE medications ADD COLUMN inventoryCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE medications ADD COLUMN expirationDate INTEGER")
                db.execSQL("CREATE TABLE IF NOT EXISTS weight_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, timestamp INTEGER NOT NULL, weight REAL NOT NULL, unit TEXT NOT NULL DEFAULT 'lbs', bodyFatPercentage REAL, waistCm REAL, notes TEXT)")
            }
        }

        private val migration5To6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medications ADD COLUMN medicationType TEXT NOT NULL DEFAULT 'biologic'")
                db.execSQL("ALTER TABLE medications ADD COLUMN isActive INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val migration6To7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add AdministrationKind and infusion fields to injection_logs
                db.execSQL("ALTER TABLE injection_logs ADD COLUMN kind TEXT NOT NULL DEFAULT 'SC_INJECTION'")
                db.execSQL("ALTER TABLE injection_logs ADD COLUMN infusionStartedAt INTEGER")
                db.execSQL("ALTER TABLE injection_logs ADD COLUMN infusionEndedAt INTEGER")
                db.execSQL("ALTER TABLE injection_logs ADD COLUMN premedication TEXT")
                db.execSQL("ALTER TABLE injection_logs ADD COLUMN reactionSeverity INTEGER")
                db.execSQL("ALTER TABLE injection_logs ADD COLUMN facility TEXT")

                // Add conditionTag to medications
                db.execSQL("ALTER TABLE medications ADD COLUMN conditionTag TEXT")

                // Add PK parameters to drugs table
                db.execSQL("ALTER TABLE drugs ADD COLUMN halfLifeHours REAL")
                db.execSQL("ALTER TABLE drugs ADD COLUMN bioavailability REAL")
                db.execSQL("ALTER TABLE drugs ADD COLUMN pkSourceNote TEXT")
                db.execSQL("ALTER TABLE drugs ADD COLUMN route TEXT")

                // Rebuild symptom_entries: SQLite cannot add a foreign key via ALTER TABLE, so the
                // injectionLogId column, its FK to injection_logs, and the kind/instrument/
                // conditionTag columns are all introduced in one table rebuild (migration4To5
                // precedent). Existing rows carry over unlinked (injectionLogId = null).
                db.execSQL("ALTER TABLE symptom_entries RENAME TO symptom_entries_v6")
                db.execSQL(
                    "CREATE TABLE symptom_entries (" +
                            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "timestamp INTEGER NOT NULL, " +
                            "severity INTEGER NOT NULL, " +
                            "symptomName TEXT NOT NULL, " +
                            "notes TEXT, " +
                            "tags TEXT NOT NULL DEFAULT '[]', " +
                            "injectionLogId INTEGER, " +
                            "kind TEXT NOT NULL DEFAULT 'SYMPTOM', " +
                            "instrument TEXT, " +
                            "conditionTag TEXT, " +
                            "FOREIGN KEY (injectionLogId) REFERENCES injection_logs(id) ON DELETE SET NULL)"
                )
                db.execSQL(
                    "INSERT INTO symptom_entries (id, timestamp, severity, symptomName, notes, tags) " +
                            "SELECT id, timestamp, severity, symptomName, notes, tags FROM symptom_entries_v6"
                )
                db.execSQL("DROP TABLE symptom_entries_v6")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_symptom_entries_injectionLogId ON symptom_entries(injectionLogId)")

                // Rebuild weight_logs the same way to add the injectionLogId FK.
                db.execSQL("ALTER TABLE weight_logs RENAME TO weight_logs_v6")
                db.execSQL(
                    "CREATE TABLE weight_logs (" +
                            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "timestamp INTEGER NOT NULL, " +
                            "weight REAL NOT NULL, " +
                            "unit TEXT NOT NULL DEFAULT 'lbs', " +
                            "bodyFatPercentage REAL, " +
                            "waistCm REAL, " +
                            "notes TEXT, " +
                            "injectionLogId INTEGER, " +
                            "FOREIGN KEY (injectionLogId) REFERENCES injection_logs(id) ON DELETE SET NULL)"
                )
                db.execSQL(
                    "INSERT INTO weight_logs (id, timestamp, weight, unit, bodyFatPercentage, waistCm, notes) " +
                            "SELECT id, timestamp, weight, unit, bodyFatPercentage, waistCm, notes FROM weight_logs_v6"
                )
                db.execSQL("DROP TABLE weight_logs_v6")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_weight_logs_injectionLogId ON weight_logs(injectionLogId)")
            }
        }

        private val migration4To5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // SQLite cannot add a foreign key via ALTER TABLE, so rebuild medications with the
                // drugId column and its FK to drugs. Existing rows carry over with drugId = null.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS drugs (" +
                            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "name TEXT NOT NULL, " +
                            "genericName TEXT, " +
                            "manufacturer TEXT, " +
                            "ndcCode TEXT, " +
                            "createdAt INTEGER NOT NULL)"
                )
                db.execSQL("ALTER TABLE medications RENAME TO medications_v4")
                db.execSQL(
                    "CREATE TABLE medications (" +
                            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "name TEXT NOT NULL, " +
                            "dosage TEXT NOT NULL, " +
                            "frequency TEXT NOT NULL, " +
                            "customIntervalDays INTEGER NOT NULL DEFAULT 14, " +
                            "deviceType TEXT NOT NULL, " +
                            "notes TEXT, " +
                            "createdAt INTEGER NOT NULL, " +
                            "isInitialLoadingDose INTEGER NOT NULL DEFAULT 0, " +
                            "loadingDoseAmount TEXT, " +
                            "inventoryCount INTEGER NOT NULL DEFAULT 0, " +
                            "expirationDate INTEGER, " +
                            "drugId INTEGER, " +
                            "FOREIGN KEY (drugId) REFERENCES drugs(id) ON DELETE SET NULL)"
                )
                db.execSQL(
                    "INSERT INTO medications (id, name, dosage, frequency, customIntervalDays, deviceType, " +
                            "notes, createdAt, isInitialLoadingDose, loadingDoseAmount, inventoryCount, expirationDate) " +
                            "SELECT id, name, dosage, frequency, customIntervalDays, deviceType, notes, createdAt, " +
                            "isInitialLoadingDose, loadingDoseAmount, inventoryCount, expirationDate " +
                            "FROM medications_v4"
                )
                db.execSQL("DROP TABLE medications_v4")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_medications_drugId ON medications(drugId)")
            }
        }

        private data class LegacyColumn(
            val name: String,
            val type: String,
            val notNull: Boolean,
            val primaryKey: Boolean
        )

        private fun convertLegacyColumn(
            database: SupportSQLiteDatabase,
            table: String,
            legacyColumn: String,
            targetColumn: String
        ) {
            if (!columnExists(database, table, legacyColumn)) return

            val columns = mutableListOf<LegacyColumn>()
            database.query("PRAGMA table_info($table)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                val typeIndex = cursor.getColumnIndexOrThrow("type")
                val notNullIndex = cursor.getColumnIndexOrThrow("notnull")
                val pkIndex = cursor.getColumnIndexOrThrow("pk")
                while (cursor.moveToNext()) {
                    columns.add(
                        LegacyColumn(
                            name = cursor.getString(nameIndex),
                            type = cursor.getString(typeIndex),
                            notNull = cursor.getInt(notNullIndex) == 1,
                            primaryKey = cursor.getInt(pkIndex) > 0
                        )
                    )
                }
            }

            // Rebuild instead of DROP COLUMN so the migration also works on Android versions whose
            // bundled SQLite predates ALTER TABLE ... DROP COLUMN (SQLite 3.35).
            val kept = columns.filter { it.name != legacyColumn }
            val rebuilt = "${table}_v2_migration"
            val definition = kept.joinToString(", ") { column ->
                val base = "`${column.name}` ${column.type}"
                when {
                    column.primaryKey -> "$base PRIMARY KEY AUTOINCREMENT NOT NULL"
                    column.notNull -> "$base NOT NULL"
                    else -> base
                }
            }
            database.execSQL("CREATE TABLE `$rebuilt` ($definition)")

            val projection = columns.joinToString(", ") { "`${it.name}`" }
            val cursor = database.query("SELECT $projection FROM `$table`")
            try {
                val legacyIndex = columns.indexOfFirst { it.name == legacyColumn }
                while (cursor.moveToNext()) {
                    val values = ContentValues()
                    for (i in columns.indices) {
                        val name = columns[i].name
                        if (i == legacyIndex) {
                            val legacyValue = if (cursor.isNull(i)) null else cursor.getString(i)
                            values.put(targetColumn, convertLegacyValue(legacyValue))
                        } else if (name == targetColumn) {
                            // The new column was added with a default before this rebuild;
                            // copying that default here would overwrite the converted value.
                            continue
                        } else if (cursor.isNull(i)) {
                            values.putNull(name)
                        } else {
                            values.put(name, cursor.getString(i))
                        }
                    }
                    database.insert(rebuilt, SQLiteDatabase.CONFLICT_REPLACE, values)
                }
            } finally {
                cursor.close()
            }
            database.execSQL("DROP TABLE `$table`")
            database.execSQL("ALTER TABLE `$rebuilt` RENAME TO `$table`")
        }

        private fun convertLegacyValue(legacyValue: String?): String {
            if (legacyValue.isNullOrBlank()) return "[]"
            return try {
                // A row may already hold JSON from a partially applied migration.
                Json.decodeFromString<List<String>>(legacyValue)
            } catch (_: Exception) {
                legacyValue.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            }.let { Json.encodeToString(it) }
        }

        private fun columnExists(
            database: SupportSQLiteDatabase,
            table: String,
            column: String
        ): Boolean {
            database.query("PRAGMA table_info($table)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIndex) == column) return true
                }
            }
            return false
        }
    }
}
