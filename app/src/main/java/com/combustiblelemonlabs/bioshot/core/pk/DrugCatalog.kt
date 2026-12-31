package com.combustiblelemonlabs.bioshot.core.pk

import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind

/**
 * Starter clinical PK reference catalog, seeded into the `drugs` table the first time the app
 * runs with an empty catalog (see [DrugSeeder]).
 *
 * Half-lives are well-established published values (product label / literature). Bioavailability
 * is intentionally left null so [PkCurvePolicy] falls back to its default rather than asserting a
 * precise value without a verified source.
 *
 * TODO(clinical): verify half-life and bioavailability against product labels before relying on
 * these curves in provider-facing reports. This is deliberately a small, high-confidence starter;
 * expand it with vetted values rather than guessing.
 */
object DrugCatalog {

    private const val SOURCE_PENDING_F =
        "Half-life per product label / published PK. Bioavailability pending clinical review."

    val seedDrugs: List<DrugEntity> = listOf(
        // --- GLP-1 / GIP receptor agonists (subcutaneous) ---
        DrugEntity(
            name = "Ozempic",
            genericName = "semaglutide",
            halfLifeHours = 168.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 1 week. $SOURCE_PENDING_F",
        ),
        DrugEntity(
            name = "Wegovy",
            genericName = "semaglutide",
            halfLifeHours = 168.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 1 week. $SOURCE_PENDING_F",
        ),
        DrugEntity(
            name = "Mounjaro",
            genericName = "tirzepatide",
            halfLifeHours = 120.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 5 days. $SOURCE_PENDING_F",
        ),
        DrugEntity(
            name = "Zepbound",
            genericName = "tirzepatide",
            halfLifeHours = 120.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 5 days. $SOURCE_PENDING_F",
        ),
        DrugEntity(
            name = "Saxenda",
            genericName = "liraglutide",
            halfLifeHours = 13.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 13 h. $SOURCE_PENDING_F",
        ),
        DrugEntity(
            name = "Victoza",
            genericName = "liraglutide",
            halfLifeHours = 13.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 13 h. $SOURCE_PENDING_F",
        ),
        // --- Biologics (subcutaneous) ---
        DrugEntity(
            name = "Humira",
            genericName = "adalimumab",
            halfLifeHours = 336.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 14 days. $SOURCE_PENDING_F",
        ),
        DrugEntity(
            name = "Enbrel",
            genericName = "etanercept",
            halfLifeHours = 102.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 102 h mean (FDA label, ±30 h after 25 mg SC; EU SmPC ~70-80 h). $SOURCE_PENDING_F",
        ),
        DrugEntity(
            name = "Simponi",
            genericName = "golimumab",
            halfLifeHours = 336.0,
            route = AdministrationKind.SC_INJECTION,
            pkSourceNote = "t½ ≈ 2 weeks (FDA label: median terminal half-life; EMA SmPC 12±3 days). $SOURCE_PENDING_F",
        ),
    )

    private val GLP1_GENERICS = setOf("semaglutide", "tirzepatide", "liraglutide")
    private val BIOLOGIC_GENERICS = setOf("adalimumab", "etanercept", "golimumab")

    /**
     * Maps a catalog drug to the medication-type bucket the wizard's type selector uses
     * ("glp1" / "biologic"), matched on generic name. Returns null when unrecognized, so the drug
     * simply won't appear under either type until it's classified here.
     */
    fun typeOf(drug: DrugEntity): String? {
        val generic = drug.genericName?.trim()?.lowercase() ?: return null
        return when {
            generic in GLP1_GENERICS -> "glp1"
            generic in BIOLOGIC_GENERICS -> "biologic"
            else -> null
        }
    }

    /**
     * Best-effort match of a free-text medication name to a catalog drug, for the wizard's
     * smart pre-select. Tries exact brand, then exact generic, then "name contains", in that
     * order. Returns null when nothing matches — the caller then leaves the drug unlinked (PK
     * falls back to the policy default) rather than guessing wrong.
     */
    fun suggestFor(medicationName: String, drugs: List<DrugEntity>): DrugEntity? {
        val query = medicationName.trim().lowercase()
        if (query.isEmpty() || drugs.isEmpty()) return null
        drugs.firstOrNull { it.name.lowercase() == query }?.let { return it }
        drugs.firstOrNull { it.genericName?.lowercase() == query }?.let { return it }
        drugs.firstOrNull { it.name.isNotBlank() && query.contains(it.name.lowercase()) }?.let { return it }
        drugs.firstOrNull { drug ->
            val generic = drug.genericName
            generic != null && query.contains(generic.lowercase())
        }?.let { return it }
        return null
    }
}
