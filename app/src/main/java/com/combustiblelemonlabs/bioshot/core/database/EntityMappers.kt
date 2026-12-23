package com.combustiblelemonlabs.bioshot.core.database

import com.combustiblelemonlabs.bioshot.core.model.Drug
import com.combustiblelemonlabs.bioshot.core.model.Medication

/**
 * Mapper functions between Room entities and domain models.
 *
 * MedicationEntity remains the single owner of persisted state; domain models are read-side
 * projections. Columns that exist only on the entity (customIntervalDays, loading dose,
 * inventory, expiration) take entity defaults when mapping domain -> entity.
 */
fun MedicationEntity.toDomain(): Medication =
    Medication(
        id = id,
        name = name,
        dosage = dosage,
        frequency = frequency,
        deviceType = deviceType,
        notes = notes,
        createdAt = createdAt,
        drugId = drugId,
    )

fun Medication.toEntity(): MedicationEntity =
    MedicationEntity(
        id = id,
        name = name,
        dosage = dosage,
        frequency = frequency,
        deviceType = deviceType,
        notes = notes,
        createdAt = createdAt,
        drugId = drugId,
    )

fun DrugEntity.toDomain(): Drug =
    Drug(
        id = id,
        name = name,
        genericName = genericName,
        manufacturer = manufacturer,
        ndcCode = ndcCode,
        createdAt = createdAt,
    )

fun Drug.toEntity(): DrugEntity =
    DrugEntity(
        id = id,
        name = name,
        genericName = genericName,
        manufacturer = manufacturer,
        ndcCode = ndcCode,
        createdAt = createdAt,
    )
