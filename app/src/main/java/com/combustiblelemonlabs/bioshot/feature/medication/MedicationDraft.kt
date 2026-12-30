package com.combustiblelemonlabs.bioshot.feature.medication

import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType

/** Wizard output, including the v4 loading-dose and inventory columns. */
data class MedicationDraft(
    val name: String,
    val dosage: String,
    val frequency: ScheduleType,
    val customIntervalDays: Int,
    val deviceType: DeviceType,
    val notes: String?,
    val isInitialLoadingDose: Boolean = false,
    val loadingIntervalsDays: List<Int>? = null,
    val inventoryCount: Int = 0,
    val expirationDate: Long? = null,
    val medicationType: String = "biologic",
    val isActive: Boolean = true,
    val drugId: Long? = null,
) {
    fun toEntity(id: Long = 0L, createdAt: Long = System.currentTimeMillis()): MedicationEntity = MedicationEntity(
        id = id,
        name = name,
        dosage = dosage,
        frequency = frequency,
        customIntervalDays = customIntervalDays,
        deviceType = deviceType,
        notes = notes,
        createdAt = createdAt,
        isInitialLoadingDose = isInitialLoadingDose,
        loadingDoseAmount = dosage.takeIf { isInitialLoadingDose && !loadingIntervalsDays.isNullOrEmpty() },
        inventoryCount = inventoryCount.coerceAtLeast(0),
        expirationDate = expirationDate,
        medicationType = medicationType,
        isActive = isActive,
        drugId = drugId,
    )
}
