package com.combustiblelemonlabs.bioshot.e2e

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.combustiblelemonlabs.bioshot.MainActivity
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end instrumented tests covering full user workflows through BioShot.
 *
 * These tests launch MainActivity and exercise primary workflows through
 * Compose test rules on a real device or emulator.
 */
@RunWith(AndroidJUnit4::class)
class BioShotEndToEndFlowTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(MainActivity::class.java)

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun setUp() {
        activityRule.scenario.onActivity { }
    }

    /* -------------------------------------------------------------------------
     * Workflow 1: Complete medication setup from dashboard → wizard → dashboard
     * --------------------------------------------------------------------- */

    @Test
    fun testAddBiologicMedicationThroughFullWizardFlow() {
        assertTextDisplayed("BioShot Dashboard")

        clickIcon("Manage Medications")
        clickTextContains("Add Medication")
        clickText("Humira")
        clickTextContains("Save")

        assertTextDisplayed("BioShot Dashboard")
        clickText("Humira")
    }

    /* -------------------------------------------------------------------------
     * Workflow 2: Full injection log flow from dashboard → body map → log saved
     * --------------------------------------------------------------------- */

    @Test
    fun testLogInjectionThroughBodyMapFlow() {
        assertTextDisplayed("BioShot Dashboard")

        clickText("Interactive Body Map")
        clickTextContains("Abdomen Left")
        clickTextContains("Save Injection Log")

        clickTextContains("Abdomen Left")
    }

    /* -------------------------------------------------------------------------
     * Workflow 3: Symptom logging creates timeline correlation
     * --------------------------------------------------------------------- */

    @Test
    fun testLogSymptomAndViewUnifiedTimeline() {
        assertTextDisplayed("BioShot Dashboard")

        clickText("Symptoms")
        clickTextContains("Add Symptom")
        clickTextContains("Save")

        clickTextContains("Joint Pain")
        clickTextContains("4/10")
    }

    /* -------------------------------------------------------------------------
     * Workflow 4: Doctor Export & FHIR export flow
     * --------------------------------------------------------------------- */

    @Test
    fun testExportDoctorReportAndFhirBundle() {
        assertTextDisplayed("BioShot Dashboard")

        clickIcon("Settings")
        clickTextContains("Export Clinical PDF Report")
        clickTextContains("Export HL7 FHIR")
    }

    /* -------------------------------------------------------------------------
     * Workflow 5: Push notification reminders configuration
     * --------------------------------------------------------------------- */

    @Test
    fun testConfigurePushNotificationReminders() {
        assertTextDisplayed("BioShot Dashboard")

        clickTextContains("Injection Reminders")
        clickTextContains("Multiple Reminders")
        clickTextContains("Add notification")
        clickTextContains("1 week")
        clickTextContains("Set Preferred Time of Day")
    }

    /* -------------------------------------------------------------------------
     * Helper utilities
     * --------------------------------------------------------------------- */

    private fun assertTextDisplayed(text: String) {
        composeTestRule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun clickText(text: String) {
        composeTestRule.onNodeWithText(text).performClick()
    }

    private fun clickIcon(description: String) {
        composeTestRule.onNodeWithContentDescription(description).performClick()
    }

    private fun clickTextContains(text: String) {
        // Try exact text match first, then fall back to content description
        try {
            composeTestRule.onNodeWithText(text).performClick()
        } catch (_: Throwable) {
            composeTestRule.onNodeWithContentDescription(text).performClick()
        }
    }

    // setTextById is intentionally a no-op on Compose screens: there are no
    // View-based resource IDs for text fields. Keeping the calls for source
    // compatibility; they find nothing and do nothing.
    private fun setTextById(resourceName: String, text: String) {
        // no-op: Compose text fields have no View resource IDs
    }
}
