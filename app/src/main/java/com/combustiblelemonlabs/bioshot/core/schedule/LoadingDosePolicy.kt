package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity

/**
 * Turns the v4 loading-dose columns into intervals that ScheduleEngine understands. The wizard
 * persists the induction description in [MedicationEntity.notes] and the loading dose amount in
 * [MedicationEntity.loadingDoseAmount]; the interval list is derived from those columns instead of
 * being split across a second, independent policy.
 */
object LoadingDosePolicy {

    /**
     * Parses "Weeks 0, 2, 4" into [14, 14] and "Days 0, 7, 14" into [7, 7]. The first entry is
     * the day-zero dose, so it is consumed by the caller rather than emitted as an interval.
     * Returns null when the description has fewer than two ordered dose points.
     */
    fun parseIntervalsDays(description: String?): List<Int>? {
        if (description.isNullOrBlank()) return null
        val text = description.trim()
        val daysPerUnit = when {
            text.startsWith("week", ignoreCase = true) -> 7
            text.startsWith("day", ignoreCase = true) -> 1
            else -> return null
        }
        val numbers = mutableListOf<Int>()
        for (match in Regex("""\d+""").findAll(text)) {
            val n = match.value.toIntOrNull() ?: return null
            numbers.add(n)
        }
        val points = numbers.toList().distinct().sorted()
        if (points.size < 2 || points.first() != 0) return null
        return points.zipWithNext { a, b -> (b - a) * daysPerUnit }
            .filter { it > 0 }
            .takeIf { it.isNotEmpty() }
    }

    /** Loading intervals for a medication, or null when it is on its standard schedule. */
    fun intervalsFor(medication: MedicationEntity): List<Int>? {
        if (!medication.isInitialLoadingDose) return null
        val induction = InductionNotes.parse(medication.notes).first
        val description = if (induction.enabled) induction.description else medication.loadingDoseAmount
        return parseIntervalsDays(description)
    }

    /** Index into the loading interval list; out-of-range values mean maintenance. */
    fun currentLoadingIndex(logCount: Int, intervalCount: Int): Int? {
        if (intervalCount <= 0 || logCount <= 0) return null
        return logCount.coerceAtMost(intervalCount)
    }

    /** Computes the next dose, feeding loading intervals into [ScheduleEngine] when configured. */
    fun nextDoseFor(
        medication: MedicationEntity,
        logs: List<InjectionLogEntity>,
        lastInjectionAt: Long = logs.maxByOrNull { it.timestamp }?.timestamp ?: medication.createdAt,
    ): ScheduleEngine.ScheduleResult {
        val intervals = intervalsFor(medication)
        val ownLogCount = logs.count { it.medicationId == medication.id }
        return ScheduleEngine.calculateNextInjection(
            lastInjectionDate = lastInjectionAt,
            scheduleType = medication.frequency,
            customIntervalDays = medication.customIntervalDays,
            loadingDoseIntervalsDays = intervals,
            currentLoadingDoseIndex = currentLoadingIndex(ownLogCount, intervals?.size ?: 0),
        )
    }
}
