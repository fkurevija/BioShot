package com.combustiblelemonlabs.bioshot.core.pk

import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Match-precedence behavior of the wizard's smart drug pre-select. Suggestions are
 * user-visible and overridable, but the precedence order (exact brand -> exact generic ->
 * substring brand -> substring generic -> null) must stay pinned: a wrong automatic match
 * becomes a wrong PK curve in provider-facing output if the user saves without noticing.
 */
class DrugCatalogTest {

    private fun drug(name: String, generic: String?) = DrugEntity(
        name = name,
        genericName = generic,
        route = AdministrationKind.SC_INJECTION,
    )

    @Test
    fun `exact brand match wins over substring matches`() {
        val drugs = listOf(drug("Humira biosimilar X", "adalimumab"), drug("Humira", "adalimumab"))
        assertEquals("Humira", DrugCatalog.suggestFor("humira", drugs)?.name)
    }

    @Test
    fun `exact generic match wins`() {
        val drugs = listOf(drug("Some Brand", "semaglutide"))
        assertEquals("Some Brand", DrugCatalog.suggestFor("semaglutide", drugs)?.name)
    }

    @Test
    fun `substring brand match is used when nothing exact matches`() {
        val drugs = listOf(drug("Mounjaro", "tirzepatide"))
        assertEquals("Mounjaro", DrugCatalog.suggestFor("I take Mounjaro weekly", drugs)?.name)
    }

    @Test
    fun `substring generic match is the last resort`() {
        val drugs = listOf(drug("Brand Z", "liraglutide"))
        assertEquals("Brand Z", DrugCatalog.suggestFor("something with liraglutide inside", drugs)?.name)
    }

    @Test
    fun `no match returns null and empty inputs are safe`() {
        val drugs = listOf(drug("Humira", "adalimumab"))
        assertNull(DrugCatalog.suggestFor("totally unrelated", drugs))
        assertNull(DrugCatalog.suggestFor("", drugs))
        assertNull(DrugCatalog.suggestFor("   ", drugs))
        assertNull(DrugCatalog.suggestFor("humira", emptyList()))
    }

    @Test
    fun `blank drug names are never substring-matched`() {
        val drugs = listOf(drug("", "adalimumab"))
        assertNull(DrugCatalog.suggestFor("random text", drugs))
    }

    @Test
    fun `typeOf classifies catalog generics and rejects unknown ones`() {
        val semaglutide = DrugCatalog.seedDrugs.first { it.genericName == "semaglutide" }
        assertEquals("glp1", DrugCatalog.typeOf(semaglutide))
        val adalimumab = DrugCatalog.seedDrugs.first { it.genericName == "adalimumab" }
        assertEquals("biologic", DrugCatalog.typeOf(adalimumab))
        assertNull(DrugCatalog.typeOf(drug("Mystery", "unobtainium")))
        assertNull(DrugCatalog.typeOf(drug("Mystery", null)))
    }

    @Test
    fun `seeded catalog half-lives carry a source note`() {
        // Every seeded drug must state where its half-life comes from; a provider-facing
        // modeled number without a source is a clinical-review failure.
        DrugCatalog.seedDrugs.forEach { drug ->
            assertNotNull("missing pkSourceNote on ${drug.name}", drug.pkSourceNote)
        }
    }
}
