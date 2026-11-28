package com.combustiblelemonlabs.bioshot.feature.symptom.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** Deterministic tests for the pure tag-grouping helper used by SymptomForm. */
class SymptomFormTest {

    @Test
    fun `chunkTags splits into full rows then a shorter last row`() {
        val tags = listOf("Pain", "Fatigue", "Stiffness", "Rash", "Nausea", "Fever", "Brain fog")
        assertEquals(
            listOf(
                listOf("Pain", "Fatigue", "Stiffness"),
                listOf("Rash", "Nausea", "Fever"),
                listOf("Brain fog"),
            ),
            chunkTags(tags),
        )
    }

    @Test
    fun `chunkTags handles empty input and custom column counts`() {
        assertEquals(emptyList<List<String>>(), chunkTags(emptyList()))
        assertEquals(
            listOf(listOf("a", "b"), listOf("c", "d"), listOf("e")),
            chunkTags(listOf("a", "b", "c", "d", "e"), columns = 2),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `chunkTags rejects a non-positive column count`() {
        chunkTags(listOf("a"), columns = 0)
    }
}
