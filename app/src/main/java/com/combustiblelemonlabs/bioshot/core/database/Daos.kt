package com.combustiblelemonlabs.bioshot.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class MedicationDao {
    @Query("SELECT * FROM medications ORDER BY createdAt DESC")
    abstract fun getAllMedications(): Flow<List<MedicationEntity>>

    @Query("SELECT * FROM medications ORDER BY createdAt DESC")
    abstract suspend fun getAllMedicationsList(): List<MedicationEntity>

    @Query("SELECT * FROM medications WHERE isActive = 1 ORDER BY createdAt DESC")
    abstract suspend fun getActiveMedicationsList(): List<MedicationEntity>

    @Query("SELECT * FROM medications WHERE isActive = 1 ORDER BY createdAt DESC")
    abstract fun getActiveMedications(): Flow<List<MedicationEntity>>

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
