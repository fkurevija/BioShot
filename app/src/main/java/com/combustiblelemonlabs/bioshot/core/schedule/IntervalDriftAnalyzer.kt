package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import java.util.concurrent.TimeUnit

/**
 * Derives *interval drift* — the difference between the actual number of days between logged
 * doses and the prescribed schedule interval — from injection logs.
 *
 * For biologics, drift is a response signal: intervals that are *shortening* (needing doses
 * sooner than prescribed) can indicate waning response / breakthrough inflammation, while
 * intervals that are *lengthening* may reflect step-down or remission. Per the design
 * guardrails this is surfaced rather than smoothed, and it is derived from logged doses —
 * nothing about it is stored.
 *
 * Pure and clock-free: it operates only on logged timestamps.
 */
object IntervalDriftAnalyzer {

    /** Coarse bucketing of average drift against the prescribed interval. */
    enum class Status {
        /** Fewer than two logged doses for this medication — no interval can be computed. */
        INSUFFICIENT_DATA,

        /** Average interval is within [ON_TRACK_TOLERANCE_DAYS] of the prescribed interval. */
        ON_TRACK,

        /** Intervals run longer than prescribed on average (drift exceeds +tolerance). */
        RUNNING_LONG,

        /**
         * Intervals run shorter than prescribed on average (drift below -tolerance). This is the
         * loss-of-response signal — worth raising with a care team.
         */
        RUNNING_SHORT,
    }

    data class Result(
        val status: Status,
        val prescribedDays: Int,
        /** Completed intervals observed for this medication (logged doses minus one). */
        val completedIntervals: Int,
        /** Mean actual inter-dose interval, in days. */
        val averageIntervalDays: Double,
        /** [averageIntervalDays] minus [prescribedDays]; positive = running long. */
        val averageDriftDays: Double,
        /** Most recent actual interval, in days — surfaced un-smoothed. */
        val latestIntervalDays: Int,
        /** [latestIntervalDays] minus [prescribedDays]. */
        val latestDriftDays: Int,
    )

    /** Magnitude of average drift (in days) within which intervals still count as on track. */
    const val ON_TRACK_TOLERANCE_DAYS = 2.0

    /**
     * Computes interval drift for [medication] from [logs]. Returns null when the schedule has
     * no defined interval (AS_NEEDED) — there is nothing to drift against. Logs are filtered to
     * this medication, sorted by timestamp, and consecutive pairs become intervals; fewer than
     * two logs yields [Status.INSUFFICIENT_DATA].
     */
    fun analyze(logs: List<InjectionLogEntity>, medication: MedicationEntity): Result? {
        val prescribedDays =
            DoseSchedule.intervalDays(medication.frequency, medication.customIntervalDays)
        if (prescribedDays <= 0) return null

        val timestamps = logs
            .filter { it.medicationId == medication.id }
            .map { it.timestamp }
            .sorted()

        if (timestamps.size < 2) {
            return Result(
                status = Status.INSUFFICIENT_DATA,
                prescribedDays = prescribedDays,
                completedIntervals = 0,
                averageIntervalDays = 0.0,
                averageDriftDays = 0.0,
                latestIntervalDays = 0,
                latestDriftDays = 0,
            )
        }

        val intervalsDays = timestamps.zipWithNext { earlier, later ->
            // Round to the nearest day rather than truncating: truncation biases every
            // interval downward by up to a full day, which can flip status near the
            // on-track tolerance (e.g. a true 57.9d interval measured as 57d).
            Math.round((later - earlier) / TimeUnit.DAYS.toMillis(1).toDouble()).toInt()
        }
        val averageInterval = intervalsDays.average()
        val averageDrift = averageInterval - prescribedDays
        val latestInterval = intervalsDays.last()
        val latestDrift = latestInterval - prescribedDays
        val status = when {
            averageDrift < -ON_TRACK_TOLERANCE_DAYS -> Status.RUNNING_SHORT
            averageDrift > ON_TRACK_TOLERANCE_DAYS -> Status.RUNNING_LONG
            else -> Status.ON_TRACK
        }
        return Result(
            status = status,
            prescribedDays = prescribedDays,
            completedIntervals = intervalsDays.size,
            averageIntervalDays = averageInterval,
            averageDriftDays = averageDrift,
            latestIntervalDays = latestInterval,
            latestDriftDays = latestDrift,
        )
    }
}