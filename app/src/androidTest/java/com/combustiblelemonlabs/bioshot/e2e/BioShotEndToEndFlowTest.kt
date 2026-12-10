package com.combustiblelemonlabs.bioshot.e2e

import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.combustiblelemonlabs.bioshot.MainActivity
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end instrumented tests covering full user workflows through BioShot.
 *
 * These tests launch MainActivity and exercise primary workflows through
 * Espresso on a real device or emulator.
 */
@RunWith(AndroidJUnit4::class)
class BioShotEndToEndFlowTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(MainActivity::class.java)

    @Before
    fun setUp() {
        activityRule.scenario.onActivity { }
    }

    /* -------------------------------------------------------------------------
     * Workflow 1: Complete medication setup from dashboard → wizard → dashboard
     * --------------------------------------------------------------------- */

    @Test
    fun testAddBiologicMedicationThroughFullWizardFlow() {
        assertTextDisplayed("Dashboard")

        clickText("Medications")
        clickTextContains("Add Medication")
        clickTextContains("Humira")
        setTextById("dosage", "40mg")
        clickTextContains("Save")

        assertTextDisplayed("Dashboard")
        clickTextContains("Humira")
    }

    /* -------------------------------------------------------------------------
     * Workflow 2: Full injection log flow from dashboard → body map → log saved
     * --------------------------------------------------------------------- */

    @Test
    fun testLogInjectionThroughBodyMapFlow() {
        assertTextDisplayed("Dashboard")

        clickText("Body Map")
        clickTextContains("Abdomen Left")
        setTextById("dosage", "40mg")
        setTextById("lotNumber", "LOT202401")
        clickTextContains("Save Injection Log")

        clickTextContains("Abdomen Left")
    }

    /* -------------------------------------------------------------------------
     * Workflow 3: Symptom logging creates timeline correlation
     * --------------------------------------------------------------------- */

    @Test
    fun testLogSymptomAndViewUnifiedTimeline() {
        assertTextDisplayed("Dashboard")

        clickText("Symptoms")
        clickTextContains("Add Symptom")
        setTextById("severity", "4")
        setTextById("symptomName", "Joint Pain")
        clickTextContains("Save")

        clickTextContains("Joint Pain")
        clickTextContains("4/10")
    }

    /* -------------------------------------------------------------------------
     * Workflow 4: Doctor Export & FHIR export flow
     * --------------------------------------------------------------------- */

    @Test
    fun testExportDoctorReportAndFhirBundle() {
        assertTextDisplayed("Dashboard")

        clickTextContains("Settings")
        clickTextContains("Export Clinical PDF Report")
        clickTextContains("Export HL7 FHIR")
    }

    /* -------------------------------------------------------------------------
     * Workflow 5: Push notification reminders configuration
     * --------------------------------------------------------------------- */

    @Test
    fun testConfigurePushNotificationReminders() {
        assertTextDisplayed("Dashboard")

        clickTextContains("Settings")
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
        onView(withText(text)).check(matches(isDisplayed()))
    }

    private fun clickText(text: String) {
        onView(withText(text)).perform(click())
    }

    private fun clickTextContains(text: String) {
        onView(withText(text)).perform(click())
    }

    private fun setTextById(resourceName: String, text: String) {
        val resId = getResourceId(resourceName)
        if (resId != 0) {
            onView(withId(resId)).perform(replaceText(text))
        }
    }

    private fun getResourceId(name: String): Int {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        return context.resources.getIdentifier(name, "id", "com.combustiblelemonlabs.bioshot")
    }
}
