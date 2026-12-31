package com.combustiblelemonlabs.bioshot.core.database

import kotlinx.coroutines.flow.Flow

interface MedicationRepository {
    fun getAllMedications(): Flow<List<MedicationEntity>>

    /** Direct (non-Flow) read of the current medication rows — the committed DB state. */
    suspend fun getAllMedicationsList(): List<MedicationEntity>
    suspend fun getMedicationById(medicationId: Long): MedicationEntity?
    suspend fun insertMedication(medication: MedicationEntity): Long
    suspend fun updateMedication(medication: MedicationEntity)
    suspend fun deleteMedication(medication: MedicationEntity)

    /**
     * Atomically deactivates every other active medication of [medication]'s type and
     * activates it, so the type can never be left with zero active medications.
     */
    suspend fun activateMedicationExclusively(medication: MedicationEntity)

    /**
     * Atomically deactivates [deactivated] and writes [replacement] (inserted when
     * [insertReplacement] is true, updated otherwise) in one transaction.
     */
    suspend fun replaceActiveMedication(
        deactivated: MedicationEntity,
        replacement: MedicationEntity,
        insertReplacement: Boolean,
    )
}

class DefaultMedicationRepository(
    private val medicationDao: MedicationDao
) : MedicationRepository {
    override fun getAllMedications(): Flow<List<MedicationEntity>> = medicationDao.getAllMedications()
    override suspend fun getAllMedicationsList(): List<MedicationEntity> = medicationDao.getAllMedicationsList()
    override suspend fun getMedicationById(medicationId: Long): MedicationEntity? = medicationDao.getMedicationById(medicationId)
    override suspend fun insertMedication(medication: MedicationEntity): Long = medicationDao.insertMedication(medication)
    override suspend fun updateMedication(medication: MedicationEntity) = medicationDao.updateMedication(medication)
    override suspend fun deleteMedication(medication: MedicationEntity) = medicationDao.deleteMedication(medication)
    override suspend fun activateMedicationExclusively(medication: MedicationEntity) =
        medicationDao.activateMedicationExclusively(medication)
    override suspend fun replaceActiveMedication(
        deactivated: MedicationEntity,
        replacement: MedicationEntity,
        insertReplacement: Boolean,
    ) = medicationDao.replaceActiveMedication(deactivated, replacement, insertReplacement)
}
