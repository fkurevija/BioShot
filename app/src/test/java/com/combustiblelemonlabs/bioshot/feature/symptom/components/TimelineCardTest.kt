package com.combustiblelemonlabs.bioshot.feature.symptom.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Real data-behaviour tests for the timeline model, replacing placeholder assertions. */
class TimelineCardTest {

    @Test
    fun `timeline items retain their identifying fields`() {
        val injection = TimelineItem(
            timestamp = 100L,
            type = TimelineType.INJECTION,
            title = "Humira",
            details = "40mg, abdomen",
            id = 1L,
        )
        val symptom = TimelineItem(
            timestamp = 200L,
            type = TimelineType.SYMPTOM,
            title = "Knee pain",
            details = "Severity 6",
            id = 2L,
        )

        assertEquals(100L, injection.timestamp)
        assertEquals("Humira", injection.title)
        assertEquals("40mg, abdomen", injection.details)
        assertEquals(1L, injection.id)
        assertEquals("Knee pain", symptom.title)
        assertNotEquals(injection.type, symptom.type)
        val edited = symptom.copy(title = "Edited")
        assertEquals("Edited", edited.title)
        assertEquals(symptom.timestamp, edited.timestamp)
        assertEquals(symptom.id, edited.id)
        assertEquals(symptom.type, edited.type)
    }

    @Test
    fun `timeline type has exactly the two supported variants`() {
        assertEquals(2, TimelineType.entries.size)
        assertEquals(listOf("INJECTION", "SYMPTOM"), TimelineType.entries.map { it.name })
    }

    @Test
    fun `timeline items can be ordered deterministically by timestamp`() {
        val older = TimelineItem(100L, TimelineType.INJECTION, "old", "", 1L)
        val newer = TimelineItem(300L, TimelineType.SYMPTOM, "new", "", 2L)
        val middle = TimelineItem(200L, TimelineType.INJECTION, "middle", "", 3L)

        assertEquals(
            listOf("new", "middle", "old"),
            listOf(older, newer, middle).sortedByDescending { it.timestamp }.map { it.title },
        )
    }
}
