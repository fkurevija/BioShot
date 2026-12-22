package com.combustiblelemonlabs.bioshot.core.notifications

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ReminderUnit(val labelSingular: String, val labelPlural: String) {
    MINUTES("minute", "minutes"),
    HOURS("hour", "hours"),
    DAYS("day", "days"),
    WEEKS("week", "weeks")
}

@Serializable
data class CustomReminder(
    val id: String = UUID.randomUUID().toString(),
    val amount: Int,
    val unit: ReminderUnit
) {
    val offsetMs: Long
        get() = when (unit) {
            // Multiply in Long so large amounts (e.g. thousands of weeks) cannot overflow Int.
            ReminderUnit.MINUTES -> amount.toLong() * 60_000
            ReminderUnit.HOURS -> amount.toLong() * 3_600_000
            ReminderUnit.DAYS -> amount.toLong() * 86_400_000
            ReminderUnit.WEEKS -> amount.toLong() * 604_800_000
        }

    fun getFormattedLabel(): String {
        if (amount == 0) return "At time of injection"
        val unitStr = if (amount == 1) unit.labelSingular else unit.labelPlural
        return "$amount $unitStr before"
    }

    fun getNotificationTextLabel(): String {
        if (amount == 0) return "is due now"
        val unitStr = if (amount == 1) unit.labelSingular else unit.labelPlural
        return when (unit) {
            ReminderUnit.DAYS -> if (amount == 1) "is due tomorrow" else "is due in $amount days"
            else -> "is due in $amount $unitStr"
        }
    }

    companion object {
        val DEFAULT_REMINDERS = listOf(
            CustomReminder(id = "default_1d", amount = 1, unit = ReminderUnit.DAYS),
            CustomReminder(id = "default_1w", amount = 1, unit = ReminderUnit.WEEKS)
        )
    }
}
