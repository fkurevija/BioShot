package com.combustiblelemonlabs.bioshot.feature.log

import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite

/**
 * A completed administration record from the injection-log form, route-aware.
 *
 * Mirrors the nullable IV columns that already exist on
 * [com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity]; SC entries leave the
 * infusion fields null. No schema change — the form simply wires the existing columns.
 */
data class InjectionLogDraft(
    val medicationId: Long,
    val site: InjectionSite,
    val dosageGiven: String,
    val lotNumber: String? = null,
    val notes: String? = null,
    val painLevel: Int? = null,
    val sideEffects: List<String> = emptyList(),
    val timestamp: Long,
    val kind: AdministrationKind = AdministrationKind.SC_INJECTION,
    val infusionStartedAt: Long? = null,
    val infusionEndedAt: Long? = null,
    val premedication: String? = null,
    val reactionSeverity: Int? = null,
    val facility: String? = null,
)

/**
 * Editable IV-infusion fields on the log form, bundled so the form signature stays small.
 * Only consulted when the selected administration kind is IV_INFUSION.
 */
data class InfusionFormValues(
    val facility: String = "",
    val premedication: String = "",
    /** 0–4 reaction grade; 0 = none observed. */
    val reactionSeverity: Int = 0,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
)