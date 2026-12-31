package com.combustiblelemonlabs.bioshot.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.model.SymptomKind
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "medications",
    foreignKeys = [
        ForeignKey(
            entity = DrugEntity::class,
            parentColumns = ["id"],
            childColumns = ["drugId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["drugId"], name = "idx_medications_drugId")]
)
data class MedicationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val dosage: String,
    val frequency: ScheduleType,
    val customIntervalDays: Int = 14,
    val deviceType: DeviceType,
    val notes: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isInitialLoadingDose: Boolean = false,
    val loadingDoseAmount: String? = null,
    val inventoryCount: Int = 0,
    val expirationDate: Long? = null,
    val drugId: Long? = null,
    val medicationType: String = "biologic",
    val isActive: Boolean = true,
    val conditionTag: String? = null
)

fun MedicationEntity.getFormattedFrequency(): String {
    return when (frequency) {
        ScheduleType.DAILY -> "Daily"
        ScheduleType.WEEKLY -> "Weekly"
        ScheduleType.BIWEEKLY -> "Every 2 Weeks"
        ScheduleType.MONTHLY -> "Monthly"
        ScheduleType.AS_NEEDED -> "As Needed"
        ScheduleType.CUSTOM -> {
            val days = customIntervalDays.coerceAtLeast(1)
            if (days % 30 == 0) {
                val months = days / 30
                "Every $months ${if (months == 1) "Month" else "Months"}"
            } else if (days % 7 == 0) {
                val weeks = days / 7
                "Every $weeks ${if (weeks == 1) "Week" else "Weeks"}"
            } else {
                "Every $days ${if (days == 1) "Day" else "Days"}"
            }
        }
    }
}

@Serializable
@Entity(tableName = "injection_logs")
data class InjectionLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val medicationId: Long,
    val timestamp: Long = System.currentTimeMillis(),
    val site: InjectionSite,
    val dosageGiven: String,
    val lotNumber: String? = null,
    val notes: String? = null,
    val painLevel: Int? = null,
    val sideEffects: List<String> = emptyList(),
    val kind: AdministrationKind = AdministrationKind.SC_INJECTION,
    val infusionStartedAt: Long? = null,
    val infusionEndedAt: Long? = null,
    val premedication: String? = null,
    val reactionSeverity: Int? = null,
    val facility: String? = null
)

@Serializable
@Entity(
    tableName = "symptom_entries",
    foreignKeys = [
        ForeignKey(
            entity = InjectionLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["injectionLogId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["injectionLogId"], name = "idx_symptom_entries_injectionLogId")]
)
data class SymptomEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val severity: Int,
    val symptomName: String,
    val notes: String? = null,
    val tags: List<String> = emptyList(),
    val injectionLogId: Long? = null,
    val kind: SymptomKind = SymptomKind.SYMPTOM,
    val instrument: String? = null,
    val conditionTag: String? = null
)

@Serializable
@Entity(
    tableName = "weight_logs",
    foreignKeys = [
        ForeignKey(
            entity = InjectionLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["injectionLogId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["injectionLogId"], name = "idx_weight_logs_injectionLogId")]
)
data class WeightLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val weight: Double,
    val unit: String = "lbs",
    val bodyFatPercentage: Double? = null,
    val waistCm: Double? = null,
    val notes: String? = null,
    val injectionLogId: Long? = null
)

@Serializable
@Entity(tableName = "drugs")
data class DrugEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val genericName: String? = null,
    val manufacturer: String? = null,
    val ndcCode: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val halfLifeHours: Double? = null,
    val bioavailability: Double? = null,
    val pkSourceNote: String? = null,
    val route: AdministrationKind? = null
)
