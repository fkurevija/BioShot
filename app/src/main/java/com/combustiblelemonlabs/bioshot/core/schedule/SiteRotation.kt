package com.combustiblelemonlabs.bioshot.core.schedule

import com.combustiblelemonlabs.bioshot.core.model.InjectionSite

/** Pure site-rotation policy shared by the injection log screen and its form. */
object SiteRotation {
    const val RECENT_WINDOW = 4

    fun recentSites(sites: List<InjectionSite>): List<InjectionSite> = sites.take(RECENT_WINDOW)

    fun isRecent(site: InjectionSite, recentSites: List<InjectionSite>): Boolean =
        site in recentSites.take(RECENT_WINDOW)

    /** First site outside the recent window; falls back to the first configured site. */
    fun recommendedSite(
        recentSites: List<InjectionSite>,
        allSites: List<InjectionSite> = InjectionSite.entries.filter { it != InjectionSite.UNKNOWN },
    ): InjectionSite {
        val recent = recentSites.take(RECENT_WINDOW).toSet()
        return allSites.firstOrNull { it !in recent } ?: allSites.first()
    }
}
