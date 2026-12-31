package com.combustiblelemonlabs.bioshot.core.database

import kotlinx.coroutines.flow.Flow

/**
 * Read access to the clinical drug catalog. The catalog is populated by `DrugSeeder` at launch;
 * the PK curve and the medication drug picker consume it here.
 */
interface DrugRepository {
    fun getAllDrugs(): Flow<List<DrugEntity>>
    suspend fun getAllDrugsList(): List<DrugEntity>
    suspend fun getDrugById(drugId: Long): DrugEntity?
}

class DefaultDrugRepository(
    private val drugDao: DrugDao
) : DrugRepository {
    override fun getAllDrugs(): Flow<List<DrugEntity>> = drugDao.getAllDrugs()
    override suspend fun getAllDrugsList(): List<DrugEntity> = drugDao.getAllDrugsList()
    override suspend fun getDrugById(drugId: Long): DrugEntity? = drugDao.getDrugById(drugId)
}
