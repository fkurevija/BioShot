package com.combustiblelemonlabs.bioshot.feature.widget

import com.combustiblelemonlabs.bioshot.core.database.MedicationDao
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Repository for widget data: reads medication state from Room without exposing Flows. */
class WidgetDataRepository(private val medicationDao: MedicationDao) {

    /** Returns the active medication whose next dose is soonest, or null if none are active. */
    suspend fun getNextShot(): MedicationEntity? = withContext(Dispatchers.Default) {
        val active = medicationDao.getActiveMedicationsList()
        if (active.isEmpty()) null else {
            active.minByOrNull { it -> nextDoseMillis(it) }
        }
    }

    /** Returns the count of active medications. */
    suspend fun getActiveMedicationCount(): Int = withContext(Dispatchers.Default) {
        medicationDao.getActiveMedicationsList().size
    }

    /** Returns the total medication count. */
    suspend fun getTotalMedicationCount(): Int = withContext(Dispatchers.Default) {
        medicationDao.getAllMedicationsList().size
    }

    private fun nextDoseMillis(medication: MedicationEntity): Long {
        val intervalDays = when (medication.frequency) {
            ScheduleType.DAILY -> 1
            ScheduleType.WEEKLY -> 7
            ScheduleType.BIWEEKLY -> 14
            ScheduleType.MONTHLY -> 30
            ScheduleType.CUSTOM -> medication.customIntervalDays.coerceAtLeast(1)
            ScheduleType.AS_NEEDED -> Long.MAX_VALUE // no scheduled next dose
        }
        if (intervalDays == Long.MAX_VALUE) return Long.MAX_VALUE

        var next = medication.createdAt
        val now = System.currentTimeMillis()
        val intervalMillis = intervalDays.toLong() * 24 * 60 * 60 * 1000L
        while (next < now) {
            next += intervalMillis
        }
        return next
    }

    fun formatNextDose(medication: MedicationEntity): String {
        val next = nextDoseMillis(medication)
        if (next == Long.MAX_VALUE) return "As needed"
        val cal = Calendar.getInstance()
        cal.timeInMillis = next
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val hour = cal.get(Calendar.HOUR)
        val minute = cal.get(Calendar.MINUTE)
        val amPm = if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
        return String.format("%d/%d %d:%02d %s", month, day, hour, minute, amPm)
    }

    fun formatFrequency(medication: MedicationEntity): String {
        return when (medication.frequency) {
            ScheduleType.DAILY -> "Daily"
            ScheduleType.WEEKLY -> "Weekly"
            ScheduleType.BIWEEKLY -> "Every 2 weeks"
            ScheduleType.MONTHLY -> "Monthly"
            ScheduleType.CUSTOM -> "Every ${medication.customIntervalDays} days"
            ScheduleType.AS_NEEDED -> "As needed"
        }
    }
}
