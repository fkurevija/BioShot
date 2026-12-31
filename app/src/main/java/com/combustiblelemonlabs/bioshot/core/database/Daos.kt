package com.combustiblelemonlabs.bioshot.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import kotlinx.coroutines.flow.Flow

@Dao
abstract class MedicationDao {
    @Query("SELECT * FROM medications ORDER BY createdAt DESC")
    abstract fun getAllMedications(): Flow<List<MedicationEntity>>

    @Query("SELECT * FROM medications ORDER BY createdAt DESC")
    abstract suspend fun getAllMedicationsList(): List<MedicationEntity>

    @Query("SELECT * FROM medications WHERE isActive = 1 ORDER BY createdAt DESC")
    abstract suspend fun getActiveMedicationsList(): List<MedicationEntity>

    @Query("SELECT * FROM medications WHERE id = :medicationId")
    abstract suspend fun getMedicationById(medicationId: Long): MedicationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertMedication(medication: MedicationEntity): Long

    @Update
    abstract suspend fun updateMedication(medication: MedicationEntity)

    @Query("DELETE FROM injection_logs WHERE medicationId = :medicationId")
    abstract suspend fun deleteInjectionLogsForMedication(medicationId: Long)

    @Delete
    abstract suspend fun deleteMedicationRow(medication: MedicationEntity)

    @Query("DELETE FROM medications")
    abstract suspend fun deleteAllMedications()

    /** Removes the medication and its logs atomically; no partial state is observable. */
    @Transaction
    open suspend fun deleteMedication(medication: MedicationEntity) {
        deleteInjectionLogsForMedication(medication.id)
        deleteMedicationRow(medication)
    }

    @Query("UPDATE medications SET isActive = 0 WHERE isActive = 1 AND medicationType = :medicationType AND id != :medicationId")
    abstract suspend fun deactivateOtherActiveOfSameType(medicationType: String, medicationId: Long)

    @Query("UPDATE medications SET isActive = 0 WHERE id = :medicationId")
    abstract suspend fun deactivateMedicationRow(medicationId: Long)

    /**
     * Deactivates every other active medication of the same type and activates [medication]
     * in a single SQLite transaction. The two writes commit together, so a crash between
     * them can never leave the medication type with zero active medications.
     */
    @Transaction
    open suspend fun activateMedicationExclusively(medication: MedicationEntity) {
        deactivateOtherActiveOfSameType(medication.medicationType, medication.id)
        updateMedication(medication.copy(isActive = true))
    }

    /**
     * Deactivates [deactivated] and writes [replacement] — inserted when [insertReplacement]
     * is true, updated in place otherwise — in a single SQLite transaction. Backs the
     * conflict dialog's Replace action so the old and new medications can never be left
     * in a half-applied state with zero active medications of the type.
     */
    @Transaction
    open suspend fun replaceActiveMedication(
        deactivated: MedicationEntity,
        replacement: MedicationEntity,
        insertReplacement: Boolean,
    ) {
        // Targeted UPDATE on isActive only: the deactivated entity may be a stale
        // snapshot, and rewriting every column could clobber concurrent edits.
        deactivateMedicationRow(deactivated.id)
        if (insertReplacement) {
            insertMedication(replacement)
        } else {
            updateMedication(replacement)
        }
    }
}

@Dao
interface InjectionLogDao {
    @Query("SELECT * FROM injection_logs ORDER BY timestamp DESC")
    fun getAllInjectionLogs(): Flow<List<InjectionLogEntity>>

    @Query("SELECT * FROM injection_logs ORDER BY timestamp DESC")
    suspend fun getAllInjectionLogsList(): List<InjectionLogEntity>

    @Query("SELECT * FROM injection_logs WHERE medicationId = :medicationId ORDER BY timestamp DESC")
    fun getLogsForMedication(medicationId: Long): Flow<List<InjectionLogEntity>>

    @Query("SELECT * FROM injection_logs WHERE id = :logId")
    suspend fun getInjectionLogById(logId: Long): InjectionLogEntity?

    /**
     * Average pain level per injection site, scoped to the injection logs that have at
     * least one linked symptom entry (correlation analytics, Shotsy P4). Pain is a
     * property of the dose, not of the symptom, so each qualifying log is counted once
     * regardless of how many symptoms are linked to it. Logs with a NULL painLevel are
     * ignored by AVG; a site whose qualifying logs all have NULL pain yields a null row.
     *
     * INNER JOIN semantics: unlinked logs and dangling injectionLogId references
     * (possible because Room does not force-enable the FK pragma) are excluded.
     */
    @Query(
        """
        SELECT il.site AS site,
               AVG(il.painLevel) AS avgPainLevel
        FROM injection_logs il
        WHERE il.id IN (
            SELECT se.injectionLogId FROM symptom_entries se
            WHERE se.injectionLogId IS NOT NULL
        )
        GROUP BY il.site
        ORDER BY il.site
        """
    )
    suspend fun getSitePainLevels(): List<SitePainStats>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInjectionLog(log: InjectionLogEntity): Long

    @Update
    suspend fun updateInjectionLog(log: InjectionLogEntity)

    @Delete
    suspend fun deleteInjectionLog(log: InjectionLogEntity)

    @Query("DELETE FROM injection_logs")
    suspend fun deleteAllInjectionLogs()
}

@Dao
interface SymptomDao {
    @Query("SELECT * FROM symptom_entries ORDER BY timestamp DESC")
    fun getAllSymptomEntries(): Flow<List<SymptomEntryEntity>>

    @Query("SELECT * FROM symptom_entries ORDER BY timestamp DESC")
    suspend fun getAllSymptomEntriesList(): List<SymptomEntryEntity>

    @Query("SELECT * FROM symptom_entries WHERE id = :entryId")
    suspend fun getSymptomEntryById(entryId: Long): SymptomEntryEntity?

    /**
     * Per-injection-site symptom aggregates for entries linked to an injection log
     * (correlation analytics, Shotsy P4 site-outcome adaptation).
     *
     * INNER JOIN on injectionLogId: unlinked entries (injectionLogId IS NULL) and
     * entries whose injectionLogId no longer resolves to an injection log are
     * excluded. Room does not force-enable the SQLite foreign key pragma, so the
     * ON DELETE SET NULL clause may not fire and dangling references are possible;
     * the join tolerates them instead of crashing or misattributing rows.
     */
    @Query(
        """
        SELECT il.site AS site,
               COUNT(*) AS symptomCount,
               AVG(se.severity) AS avgSeverity,
               MAX(se.severity) AS maxSeverity
        FROM symptom_entries se
        INNER JOIN injection_logs il ON se.injectionLogId = il.id
        GROUP BY il.site
        ORDER BY il.site
        """
    )
    suspend fun getSiteSymptomStats(): List<SiteSymptomStats>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSymptomEntry(entry: SymptomEntryEntity): Long

    @Update
    suspend fun updateSymptomEntry(entry: SymptomEntryEntity)

    @Delete
    suspend fun deleteSymptomEntry(entry: SymptomEntryEntity)

    @Query("DELETE FROM symptom_entries")
    suspend fun deleteAllSymptomEntries()
}

@Dao
interface WeightDao {
    @Query("SELECT * FROM weight_logs ORDER BY timestamp DESC")
    fun getAllWeightLogs(): Flow<List<WeightLogEntity>>

    @Query("SELECT * FROM weight_logs ORDER BY timestamp DESC")
    suspend fun getAllWeightLogsList(): List<WeightLogEntity>

    @Query("SELECT * FROM weight_logs WHERE id = :logId")
    suspend fun getWeightLogById(logId: Long): WeightLogEntity?

    /**
     * Weight logs linked to an injection log, grouped by the dose actually given at that
     * log (injection_logs.dosageGiven) — the BioShot stand-in for Shotsy's per-dose-step
     * weight segmentation (P6): the dose step is the medication's dosage at the time of
     * the log. Logs from different medications that share a dosageGiven string pool
     * together, by design.
     *
     * INNER JOIN: unlinked weight logs (injectionLogId IS NULL) and dangling references
     * (possible because Room does not force-enable the FK pragma) are excluded.
     */
    @Query(
        """
        SELECT il.dosageGiven AS dosageGiven,
               COUNT(*) AS weightLogCount,
               AVG(wl.weight) AS avgWeight,
               MIN(wl.weight) AS minWeight,
               MAX(wl.weight) AS maxWeight
        FROM weight_logs wl
        INNER JOIN injection_logs il ON wl.injectionLogId = il.id
        GROUP BY il.dosageGiven
        ORDER BY il.dosageGiven
        """
    )
    suspend fun getDoseStepWeightStats(): List<DoseStepWeightStats>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeightLog(log: WeightLogEntity): Long

    @Update
    suspend fun updateWeightLog(log: WeightLogEntity)

    @Delete
    suspend fun deleteWeightLog(log: WeightLogEntity)

    @Query("DELETE FROM weight_logs")
    suspend fun deleteAllWeightLogs()
}

@Dao
interface DrugDao {
    @Query("SELECT * FROM drugs ORDER BY name ASC")
    fun getAllDrugs(): Flow<List<DrugEntity>>

    @Query("SELECT * FROM drugs ORDER BY name ASC")
    suspend fun getAllDrugsList(): List<DrugEntity>

    @Query("SELECT * FROM drugs WHERE id = :drugId")
    suspend fun getDrugById(drugId: Long): DrugEntity?

    @Query("SELECT * FROM drugs WHERE ndcCode = :ndcCode")
    suspend fun getDrugByNdcCode(ndcCode: String): DrugEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDrug(drug: DrugEntity): Long

    @Update
    suspend fun updateDrug(drug: DrugEntity)

    @Delete
    suspend fun deleteDrug(drug: DrugEntity)

    @Query("DELETE FROM drugs")
    suspend fun deleteAllDrugs()
}

// ---------------------------------------------------------------------------
// Room query projections for correlation analytics (core/analytics).
// The column aliases in the @Query methods above map onto these shapes. They
// are query results, not entities: no table, no schema version impact.
// ---------------------------------------------------------------------------

/**
 * Per-site symptom aggregates for symptom entries linked to an injection log.
 * [site] is read back through the registered InjectionSite type converter.
 */
data class SiteSymptomStats(
    val site: InjectionSite,
    val symptomCount: Int,
    val avgSeverity: Double,
    val maxSeverity: Int
)

/**
 * Average pain level per injection site across the injection logs that have at
 * least one linked symptom entry. Null when every qualifying log at the site
 * has a NULL painLevel (SQLite AVG ignores NULLs and returns NULL for none).
 */
data class SitePainStats(
    val site: InjectionSite,
    val avgPainLevel: Double?
)

/**
 * Weight aggregates grouped by the dosage recorded on the linked injection log
 * (the dose step). Weight is REAL NOT NULL, so avg/min/max are non-null for any
 * returned group.
 */
data class DoseStepWeightStats(
    val dosageGiven: String,
    val weightLogCount: Int,
    val avgWeight: Double,
    val minWeight: Double,
    val maxWeight: Double
)
