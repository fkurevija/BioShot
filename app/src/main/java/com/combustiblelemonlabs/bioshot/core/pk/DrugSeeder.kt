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
 */
object DrugSeeder {

    private val attempted = AtomicBoolean(false)

    suspend fun seedIfEmpty(db: BioShotDatabase) {
        if (!attempted.compareAndSet(false, true)) return
        val drugDao = db.drugDao()
        val existingNames = drugDao.getAllDrugsList().mapTo(mutableSetOf()) { it.name.trim().lowercase() }
        DrugCatalog.seedDrugs.forEach { drug ->
            if (drug.name.trim().lowercase() !in existingNames) {
                drugDao.insertDrug(drug)
            }
        }
    }
}