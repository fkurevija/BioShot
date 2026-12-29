package com.combustiblelemonlabs.bioshot.core.analytics

import com.combustiblelemonlabs.bioshot.core.database.DoseStepWeightStats
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogDao
import com.combustiblelemonlabs.bioshot.core.database.SymptomDao
import com.combustiblelemonlabs.bioshot.core.database.WeightDao
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite

/**
 * One row per injection site for the site-outcome analytics (Shotsy P4 adaptation):
 * symptom volume and severity from symptom entries linked to injections at that
 * site, plus the average pain level recorded on those injections.
 *
 * [avgPainLevel] is null when no qualifying injection at the site recorded a pain
 * level. A site with no linked symptom entries never appears in the result.
 */
data class SiteOutcome(
    val site: InjectionSite,
    val symptomCount: Int,
    val avgSeverity: Double,
    val maxSeverity: Int,
    val avgPainLevel: Double?
)

/**
 * Read-only correlation analytics over the FK-linked dose data (schema v7:
 * symptom_entries.injectionLogId and weight_logs.injectionLogId -> injection_logs.id).
 *
 * Dangling-tolerance: Room does not force-enable the SQLite foreign key pragma, so
 * ON DELETE SET NULL may not fire and child rows can reference deleted injection
 * logs. Every underlying query uses INNER JOIN (or an IN-subquery), which silently
 * excludes both unlinked rows (injectionLogId IS NULL) and rows whose reference no
 * longer resolves, instead of crashing or misattributing them.
 *
 * This is a data-layer helper only: it computes aggregates, it renders nothing.
 */
class CorrelationAnalytics(
    private val symptomDao: SymptomDao,
    private val injectionLogDao: InjectionLogDao,
    private val weightDao: WeightDao
) {

    /**
     * Per-site outcomes: linked symptom count, average/max severity, and the average
     * pain level of the injections those symptoms are linked to. Ordered by site name.
     *
     * The pain figure is averaged per injection log (not per symptom), so a dose with
     * several linked symptoms contributes its pain level once. Sites are taken from
     * the symptom aggregates; the pain query is scoped to logs with at least one
     * linked symptom, so every pain row necessarily has a matching symptom row.
     */
    suspend fun siteOutcomes(): List<SiteOutcome> {
        val symptomStats = symptomDao.getSiteSymptomStats().associateBy { it.site }
        val painBySite = injectionLogDao.getSitePainLevels().associateBy { it.site }
        return symptomStats.values
            .sortedBy { it.site.name }
            .map { stats ->
                SiteOutcome(
                    site = stats.site,
                    symptomCount = stats.symptomCount,
                    avgSeverity = stats.avgSeverity,
                    maxSeverity = stats.maxSeverity,
                    avgPainLevel = painBySite[stats.site]?.avgPainLevel
                )
            }
    }

    /**
     * Weight aggregates grouped by dose step — the dosage recorded on the linked
     * injection log (injection_logs.dosageGiven), the BioShot stand-in for Shotsy's
     * per-dose-step segmentation (P6). Unlinked and dangling weight logs are excluded
     * by the underlying INNER JOIN. Ordered by dosage string.
     */
    suspend fun weightByDoseStep(): List<DoseStepWeightStats> =
        weightDao.getDoseStepWeightStats()
}