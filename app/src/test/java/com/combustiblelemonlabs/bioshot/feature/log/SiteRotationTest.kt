package com.combustiblelemonlabs.bioshot.feature.log

import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.schedule.SiteRotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic tests for the extracted site-rotation policy. */
class SiteRotationTest {

    @Test
    fun `recommendedSite skips sites used in the recent window`() {
        val recent = listOf(
            InjectionSite.ABDOMEN_LEFT,
            InjectionSite.ABDOMEN_RIGHT,
            InjectionSite.THIGH_LEFT,
        )
        assertEquals(InjectionSite.THIGH_RIGHT, SiteRotation.recommendedSite(recent))
    }

    @Test
    fun `recent window ignores entries beyond four`() {
        val recent = listOf(
            InjectionSite.ABDOMEN_LEFT,
            InjectionSite.ABDOMEN_RIGHT,
            InjectionSite.THIGH_LEFT,
            InjectionSite.THIGH_RIGHT,
            InjectionSite.ARM_LEFT,
        )
        assertEquals(InjectionSite.ARM_LEFT, SiteRotation.recommendedSite(recent))
        assertEquals(
            listOf(
                InjectionSite.ABDOMEN_LEFT,
                InjectionSite.ABDOMEN_RIGHT,
                InjectionSite.THIGH_LEFT,
                InjectionSite.THIGH_RIGHT,
            ),
            SiteRotation.recentSites(recent),
        )
    }

    @Test
    fun `isRecent only considers the recent window`() {
        val recent = listOf(
            InjectionSite.ABDOMEN_LEFT,
            InjectionSite.ABDOMEN_RIGHT,
            InjectionSite.THIGH_LEFT,
            InjectionSite.THIGH_RIGHT,
        )
        assertTrue(SiteRotation.isRecent(InjectionSite.ABDOMEN_LEFT, recent))
        assertFalse(SiteRotation.isRecent(InjectionSite.ARM_LEFT, recent))
    }

    @Test
    fun `recommendedSite falls back to first site when all configured sites are recent`() {
        val sites = listOf(InjectionSite.ABDOMEN_LEFT, InjectionSite.ABDOMEN_RIGHT)
        assertEquals(sites.first(), SiteRotation.recommendedSite(sites, allSites = sites))
    }
}
