package com.combustiblelemonlabs.bioshot.e2e

import android.Manifest
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntil
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.ext.junit.rules.GrantPermissionRule
import com.combustiblelemonlabs.bioshot.MainActivity
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end instrumented tests covering full user workflows through BioShot.
 *
 * Each test starts fresh on the Dashboard screen and navigates between screens
 * using the bottom navigation bar (contentDescription-based) and icon buttons.
 * Tests verify screen titles and key interactive elements are present.
 */
@RunWith(AndroidJUnit4::class)
class BioShotEndToEndFlowTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(MainActivity::class.java)

    @get:Rule
    val composeTestRule = createComposeRule()

    // POST_NOTIFICATIONS must be granted before the activity starts so the
    // reminders switch can actually flip on/off instead of hitting the
    // permission-denied branch. Declared first so it runs before activityRule.
    @get:Rule
    val notificationPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    @Before
    fun setUp() {
        activityRule.scenario.onActivity { }
    }

    /* -------------------------------------------------------------------------
     * Workflow 1: Navigate from dashboard to medications and back
     * --------------------------------------------------------------------- */

    @Test
    fun testNavigateDashboardToMedicationsAndBack() {
        assertTextPresent("BioShot Dashboard")

        // Navigate to Medications via icon button
        clickIcon("Manage Medications")

        // Verify we're on the Medications screen (Add Medication FAB present)
        assertContentDescriptionPresent("Add Medication")

        // Return to Dashboard via bottom nav
        clickContentDescription("Dashboard")
        assertTextPresent("BioShot Dashboard")
    }

    /* -------------------------------------------------------------------------
     * Workflow 2: Navigate from dashboard to body map and back
     * --------------------------------------------------------------------- */

    @Test
    fun testNavigateDashboardToBodyMapAndBack() {
        assertTextPresent("BioShot Dashboard")

        // Navigate to Body Map / Injection Log via bottom nav
        clickContentDescription("Body Map")

        // Return to Dashboard via bottom nav
        clickContentDescription("Dashboard")
        assertTextPresent("BioShot Dashboard")
    }

    /* -------------------------------------------------------------------------
     * Workflow 3: Navigate from dashboard to symptoms and back
     * --------------------------------------------------------------------- */

    @Test
    fun testNavigateDashboardToSymptomsAndBack() {
        assertTextPresent("BioShot Dashboard")

        // Navigate to Symptom Diary via bottom nav
        clickContentDescription("Symptoms")
        assertTextPresent("Track Symptoms & Flare-ups")

        // Return to Dashboard via bottom nav
        clickContentDescription("Dashboard")
        assertTextPresent("BioShot Dashboard")
    }

    /* -------------------------------------------------------------------------
     * Workflow 4: Navigate from dashboard to settings and verify sections
     * --------------------------------------------------------------------- */

    @Test
    fun testNavigateDashboardToSettingsAndVerifySections() {
        assertTextPresent("BioShot Dashboard")

        // Navigate to Settings via icon button
        clickIcon("Settings")

        // Verify key settings sections are present
        assertTextPresent("Injection Reminders")
        assertTextPresent("Export Clinical PDF Report (with PK Chart)")
        assertTextPresent("Export HL7 FHIR (JSON) for EHRs")

        // Return to Dashboard via bottom nav
        clickContentDescription("Dashboard")
        assertTextPresent("BioShot Dashboard")
    }

    /* -------------------------------------------------------------------------
     * Workflow 5: Settings interactions (exercises the split screens)
     * --------------------------------------------------------------------- */

    @Test
    fun testSettingsInteractions() {
        assertTextPresent("BioShot Dashboard")

        // Navigate to Settings via icon button
        clickIcon("Settings")

        // Verify all five concern sections are present post-split
        assertTextPresent("Injection Reminders")
        assertTextPresent("Dark Theme")
        assertTextPresent("Check for Database Errors")
        assertTextPresent("Backup Your Data")
        assertTextPresent("Import My Data")
        assertTextPresent("Export Clinical PDF Report (with PK Chart)")

        // --- Reminders: toggle on/off ---
        val remindersToggle = composeTestRule.onNodeWithContentDescription("Reminders toggle")
        remindersToggle.assertIsNotChecked()
        remindersToggle.performClick()
        waitForChecked("Reminders toggle", checked = true)
        remindersToggle.performClick()
        waitForChecked("Reminders toggle", checked = false)

        // --- Reminder time: open picker and save ---
        clickText("Set Preferred Time of Day")
        assertTextPresent("Configure Preferred Time of Day")
        clickText("Save Time")
        waitForText("Preferred daily time: 09:00")

        // --- Dark theme: toggle on/off ---
        val darkThemeToggle = composeTestRule.onNodeWithContentDescription("Dark theme toggle")
        darkThemeToggle.performClick()
        waitForChecked("Dark theme toggle", checked = true)
        darkThemeToggle.performClick()
        waitForChecked("Dark theme toggle", checked = false)

        // --- Database: check for errors ---
        clickContentDescription("Check database errors")
        waitForText("No Database Errors Found")

        // Return to Dashboard via bottom nav
        clickContentDescription("Dashboard")
        assertTextPresent("BioShot Dashboard")
    }

    /* -------------------------------------------------------------------------
     * Helper utilities
     * --------------------------------------------------------------------- */

    private fun assertTextPresent(text: String) {
        composeTestRule.onNodeWithText(text).assertExists()
    }

    private fun assertContentDescriptionPresent(description: String) {
        composeTestRule
            .onNodeWithContentDescription(description, useUnmergedTree = true)
            .assertExists()
    }

    private fun clickText(text: String) {
        composeTestRule.onNodeWithText(text).performClick()
    }

    private fun clickTextContains(text: String) {
        // Try exact text match first, then fall back to content description
        // (icons set contentDescription rather than visible text)
        try {
            composeTestRule.onNodeWithText(text).performClick()
        } catch (_: Throwable) {
            composeTestRule.onNodeWithContentDescription(text).performClick()
        }
    }

    private fun clickIcon(description: String) {
        composeTestRule.onNodeWithContentDescription(description).performClick()
    }

    // Navigation bar items merge their semantics, so we must use
    // useUnmergedTree = true to reach the inner Icon's contentDescription.
    private fun clickContentDescription(description: String) {
        composeTestRule
            .onNodeWithContentDescription(description, useUnmergedTree = true)
            .performClick()
    }

    private fun waitForText(text: String) {
        composeTestRule.waitUntil {
            try {
                composeTestRule.onNodeWithText(text).assertExists()
                true
            } catch (_: AssertionError) {
                false
            }
        }
    }

    private fun waitForChecked(description: String, checked: Boolean) {
        composeTestRule.waitUntil {
            try {
                val node = composeTestRule.onNodeWithContentDescription(description)
                if (checked) {
                    node.assertIsChecked()
                } else {
                    node.assertIsNotChecked()
                }
                true
            } catch (_: AssertionError) {
                false
            }
        }
    }

    // setTextById is intentionally a no-op on Compose screens: there are no
    // View-based resource IDs for text fields. Keeping the calls for source
    // compatibility; they find nothing and do nothing.
    private fun setTextById(resourceName: String, text: String) {
        // no-op: Compose text fields have no View resource IDs
    }
}
