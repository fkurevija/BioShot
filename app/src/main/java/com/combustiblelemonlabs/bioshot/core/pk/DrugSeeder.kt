package com.combustiblelemonlabs.bioshot.core.pk

import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reconciles [DrugCatalog.seedDrugs] into the `drugs` table: the first run seeds the catalog, and
 * later runs add any catalog drugs that weren't present before (e.g. entries added after the
 * user's first launch). Existing rows are left untouched so their ids — which active medications
 * may reference via `drugId` — never change.
 *
 * Idempotent by design: a process-level guard allows a single reconcile attempt per process.
 * A failed attempt releases the guard so the next launch (or a retry after [reset]) tries again;
 * an empty catalog is safe — [com.combustiblelemonlabs.bioshot.core.pk.PkCurvePolicy] falls back
 * to its default half-life for unlinked medications.
 */
object DrugSeeder {

    private val attempted = AtomicBoolean(false)

    /** Releases the once-per-process guard so the next [seedIfEmpty] runs again
     *  (e.g. after the database is reset and the catalog is empty). */
    fun reset() {
        attempted.set(false)
    }

    suspend fun seedIfEmpty(db: BioShotDatabase) {
        if (!attempted.compareAndSet(false, true)) return
        try {
            val drugDao = db.drugDao()
            val existingNames = drugDao.getAllDrugsList().mapTo(mutableSetOf()) { it.name.trim().lowercase() }
            DrugCatalog.seedDrugs.forEach { drug ->
                if (drug.name.trim().lowercase() !in existingNames) {
                    drugDao.insertDrug(drug)
                }
            }
        } catch (t: Throwable) {
            // Never leave the catalog stuck empty for the rest of the process: release the
            // guard so a later attempt can retry. Callers decide how to surface the failure.
            attempted.set(false)
            throw t
        }
    }
}
