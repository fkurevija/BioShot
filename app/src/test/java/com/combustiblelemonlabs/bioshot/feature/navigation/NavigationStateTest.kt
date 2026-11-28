package com.combustiblelemonlabs.bioshot.feature.navigation

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** Route keys must round-trip so rememberNavBackStack can restore them after rotation. */
class NavigationStateTest {

    private val json = Json { allowStructuredMapKeys = true }

    @Test
    fun `wizard key preserves the edited medication id`() {
        val key = Screen.MedicationSetupWizard(medicationId = 42L)
        val encoded = json.encodeToString(Screen.serializer(), key)
        assertEquals(key, json.decodeFromString(Screen.serializer(), encoded))
    }

    @Test
    fun `wizard key for a new medication preserves null id`() {
        val key = Screen.MedicationSetupWizard()
        val encoded = json.encodeToString(Screen.serializer(), key)
        assertEquals(key, json.decodeFromString(Screen.serializer(), encoded))
    }

    @Test
    fun `all destinations round trip`() {
        val keys: List<Screen> = listOf(
            Screen.Dashboard,
            Screen.MedicationList,
            Screen.MedicationSetupWizard(),
            Screen.InjectionLog,
            Screen.SymptomDiary,
            Screen.PkChart,
            Screen.DoctorExportAndSettings,
        )
        keys.forEach { key ->
            val encoded = json.encodeToString(Screen.serializer(), key)
            assertEquals(key, json.decodeFromString(Screen.serializer(), encoded))
        }
    }
}
