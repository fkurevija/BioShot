package com.combustiblelemonlabs.bioshot.core.schedule

/** Typed induction-phase field that is serialized into the medication's free-text notes. */
data class InductionPhase(val enabled: Boolean, val description: String)

object InductionNotes {
    private const val PREFIX = "Induction Phase: "
    private const val SEPARATOR = ". "

    const val DEFAULT_DESCRIPTION = "Weeks 0, 2, 4 (Standard Biologic Induction)"

    fun default(): InductionPhase = InductionPhase(false, DEFAULT_DESCRIPTION)

    /** Splits a combined notes string into the typed induction field and the plain notes. */
    fun parse(notes: String?): Pair<InductionPhase, String> {
        val raw = notes?.trim().orEmpty()
        if (!raw.startsWith(PREFIX)) return default() to raw
        val rest = raw.removePrefix(PREFIX)
        val cut = rest.indexOf(SEPARATOR)
        val description = (if (cut >= 0) rest.substring(0, cut) else rest).trim()
        val plain = if (cut >= 0) rest.substring(cut + SEPARATOR.length).trim() else ""
        val phase = if (description.isEmpty()) default() else InductionPhase(true, description)
        return phase to plain
    }

    /** Serializes the induction field and plain notes; returns null when both are blank. */
    fun format(phase: InductionPhase, plainNotes: String): String? {
        val plain = plainNotes.trim()
        val head = if (phase.enabled && phase.description.isNotBlank()) "$PREFIX${phase.description.trim()}" else ""
        return when {
            head.isNotEmpty() && plain.isNotEmpty() -> "$head$SEPARATOR$plain"
            head.isNotEmpty() -> head
            plain.isNotEmpty() -> plain
            else -> null
        }
    }
}
