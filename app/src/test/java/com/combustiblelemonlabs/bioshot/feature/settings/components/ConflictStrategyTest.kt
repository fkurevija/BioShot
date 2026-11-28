package com.combustiblelemonlabs.bioshot.feature.settings.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** The import dialog's conflict-strategy enum is pure UI-independent domain data. */
class ConflictStrategyTest {

    @Test
    fun `labels match the three import choices`() {
        assertEquals(3, ConflictStrategy.entries.size)
        assertEquals(
            listOf("Merge (Combine with existing)", "Overwrite (Replace existing data)", "Skip duplicates (Keep existing)"),
            ConflictStrategy.entries.map { it.label },
        )
        assertEquals("Merge (Combine with existing)", ConflictStrategy.MERGE.label)
        assertEquals("Overwrite (Replace existing data)", ConflictStrategy.OVERWRITE.label)
        assertEquals("Skip duplicates (Keep existing)", ConflictStrategy.SKIP.label)
        ConflictStrategy.entries.forEach { assertEquals(it, ConflictStrategy.valueOf(it.name)) }
    }
}
