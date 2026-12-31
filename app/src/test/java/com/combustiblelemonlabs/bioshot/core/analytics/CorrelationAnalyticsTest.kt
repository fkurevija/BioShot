package com.combustiblelemonlabs.bioshot.core.analytics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.SymptomEntryEntity
import com.combustiblelemonlabs.bioshot.core.database.WeightLogEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

/**
 * Data-layer tests for the FK-linked correlation analytics (schema v7 injectionLogId).
 * Each test gets its own database file (Windows MAX_PATH-safe short name) so Room IO
 * threads from one test can never race another test's file deletion.
 */
@RunWith(RobolectricTestRunner::class)
class CorrelationAnalyticsTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private lateinit var db: BioShotDatabase
    private lateinit var analytics: CorrelationAnalytics

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "ca_${UUID.randomUUID().toString().take(8)}"
        BioShotDatabase.recreateTestDatabase(context, dbName)
        db = BioShotDatabase.getDatabase(context, dbName)
        analytics = CorrelationAnalytics(db.symptomDao(), db.injectionLogDao(), db.weightDao())
    }

    @After
    fun tearDown() {
        db.close()
        BioShotDatabase.recreateTestDatabase(context, dbName)
    }

    // --- seeding helpers ---------------------------------------------------

    private suspend fun seedMedication(name: String = "Humira"): Long =
        db.medicationDao().insertMedication(
            MedicationEntity(
                name = name,
                dosage = "40mg",
                frequency = ScheduleType.WEEKLY,
                deviceType = DeviceType.PEN
            )
        )

    private suspend fun seedLog(
        medicationId: Long,
        site: InjectionSite,
        dosageGiven: String,
        painLevel: Int?,
        timestamp: Long
    ): Long = db.injectionLogDao().insertInjectionLog(
        InjectionLogEntity(
            medicationId = medicationId,
            timestamp = timestamp,
            site = site,
            dosageGiven = dosageGiven,
            painLevel = painLevel
        )
    )

    private suspend fun seedSymptom(
        severity: Int,
        injectionLogId: Long?,
        timestamp: Long = 1_000L
    ): Long = db.symptomDao().insertSymptomEntry(
        SymptomEntryEntity(
            timestamp = timestamp,
            severity = severity,
            symptomName = "flare",
            injectionLogId = injectionLogId
        )
    )

    private suspend fun seedWeight(weight: Double, injectionLogId: Long?): Long =
        db.weightDao().insertWeightLog(
            WeightLogEntity(timestamp = 1_000L, weight = weight, injectionLogId = injectionLogId)
        )

    /**
     * Inserts a row whose injectionLogId points at a log that does not exist. The test
     * driver enforces FK constraints, so the pragma is temporarily disabled to create
     * the dangling state that production can exhibit (the app never relies on
     * ON DELETE SET NULL firing, since Room does not force-enable the pragma).
     * Returns the new row id.
     */
    private fun insertDanglingRow(
        table: String,
        values: android.content.ContentValues
    ): Long {
        val conn = db.openHelper.writableDatabase
        conn.execSQL("PRAGMA foreign_keys = OFF")
        try {
            // CONFLICT_NONE (0): a plain insert; conflicts are not expected here.
            val rowId = conn.insert(table, 0, values)
            check(rowId != -1L) { "dangling row insert failed for $table" }
            return rowId
        } finally {
            conn.execSQL("PRAGMA foreign_keys = ON")
        }
    }

    private fun danglingSymptomValues(severity: Int, danglingLogId: Long) =
        android.content.ContentValues().apply {
            put("timestamp", 1_000L)
            put("severity", severity)
            put("symptomName", "flare")
            put("tags", "[]")
            put("injectionLogId", danglingLogId)
            put("kind", "SYMPTOM")
        }

    private fun danglingWeightValues(weight: Double, danglingLogId: Long) =
        android.content.ContentValues().apply {
            put("timestamp", 1_000L)
            put("weight", weight)
            put("unit", "lbs")
            put("injectionLogId", danglingLogId)
        }

    // --- site outcomes -----------------------------------------------------

    @Test
    fun `site outcomes aggregate linked symptoms and per-log pain`() = runBlocking {
        val med = seedMedication()
        // Two ABDOMEN_LEFT doses: log A has two linked symptoms, log B has one.
        val logA = seedLog(med, InjectionSite.ABDOMEN_LEFT, "40mg", painLevel = 4, timestamp = 1_000L)
        val logB = seedLog(med, InjectionSite.ABDOMEN_LEFT, "40mg", painLevel = 6, timestamp = 2_000L)
        // THIGH_RIGHT dose with no recorded pain level.
        val logC = seedLog(med, InjectionSite.THIGH_RIGHT, "40mg", painLevel = null, timestamp = 3_000L)

        seedSymptom(severity = 3, injectionLogId = logA)
        seedSymptom(severity = 5, injectionLogId = logA)
        seedSymptom(severity = 7, injectionLogId = logB)
        seedSymptom(severity = 2, injectionLogId = logC)

        val outcomes = analytics.siteOutcomes()
        assertEquals(2, outcomes.size)

        val abdomen = outcomes[0]
        assertEquals(InjectionSite.ABDOMEN_LEFT, abdomen.site)
        assertEquals(3, abdomen.symptomCount)
        assertEquals(5.0, abdomen.avgSeverity, 0.0001) // (3 + 5 + 7) / 3
        assertEquals(7, abdomen.maxSeverity)
        // Pain averages per injection log, not per symptom: (4 + 6) / 2, the two
        // symptoms on logA must not double-count its pain level.
        assertEquals(5.0, abdomen.avgPainLevel!!, 0.0001)

        val thigh = outcomes[1]
        assertEquals(InjectionSite.THIGH_RIGHT, thigh.site)
        assertEquals(1, thigh.symptomCount)
        assertEquals(2.0, thigh.avgSeverity, 0.0001)
        assertEquals(2, thigh.maxSeverity)
        assertNull(thigh.avgPainLevel) // the only linked log recorded no pain
    }

    @Test
    fun `site outcomes exclude unlinked and dangling symptom rows`() = runBlocking {
        val med = seedMedication()
        val linked = seedLog(med, InjectionSite.ABDOMEN_RIGHT, "40mg", painLevel = 2, timestamp = 1_000L)

        seedSymptom(severity = 4, injectionLogId = linked)
        // Unlinked row: must not contribute to any site.
        seedSymptom(severity = 9, injectionLogId = null)
        // Dangling row: production can carry references that no longer resolve (Room does
        // not force the FK pragma, so ON DELETE SET NULL may never fire). The query must
        // ignore it rather than crash or attribute it to a site.
        val dangling = insertDanglingRow("symptom_entries", danglingSymptomValues(8, 999_999L))
        assertEquals(999_999L, db.symptomDao().getSymptomEntryById(dangling)?.injectionLogId)

        val outcomes = analytics.siteOutcomes()
        assertEquals(1, outcomes.size)
        assertEquals(InjectionSite.ABDOMEN_RIGHT, outcomes[0].site)
        assertEquals(1, outcomes[0].symptomCount)
        assertEquals(4.0, outcomes[0].avgSeverity, 0.0001)
        assertEquals(2.0, outcomes[0].avgPainLevel!!, 0.0001)
    }

    @Test
    fun `site outcomes empty without linked symptom rows`() = runBlocking {
        // Completely empty tables.
        assertTrue(analytics.siteOutcomes().isEmpty())

        // Data exists but nothing is linked: still empty, no phantom site rows.
        val med = seedMedication()
        seedLog(med, InjectionSite.ABDOMEN_LEFT, "40mg", painLevel = 5, timestamp = 1_000L)
        seedSymptom(severity = 6, injectionLogId = null)
        assertTrue(analytics.siteOutcomes().isEmpty())
    }

    // --- weight by dose step -------------------------------------------------

    @Test
    fun `weight by dose step groups linked logs by dosage given`() = runBlocking {
        val med = seedMedication()
        val lowDose1 = seedLog(med, InjectionSite.ABDOMEN_LEFT, "0.5mg", painLevel = null, timestamp = 1_000L)
        val lowDose2 = seedLog(med, InjectionSite.THIGH_LEFT, "0.5mg", painLevel = null, timestamp = 2_000L)
        val highDose = seedLog(med, InjectionSite.ABDOMEN_RIGHT, "1mg", painLevel = null, timestamp = 3_000L)

        seedWeight(170.0, lowDose1)
        seedWeight(172.0, lowDose2)
        seedWeight(168.0, highDose)
        // Unlinked and dangling weight rows must not pollute any dose step.
        seedWeight(200.0, null)
        insertDanglingRow("weight_logs", danglingWeightValues(210.0, 999_999L))

        val steps = analytics.weightByDoseStep()
        assertEquals(2, steps.size)

        val low = steps[0]
        assertEquals("0.5mg", low.dosageGiven)
        assertEquals(2, low.weightLogCount)
        assertEquals(171.0, low.avgWeight, 0.0001)
        assertEquals(170.0, low.minWeight, 0.0001)
        assertEquals(172.0, low.maxWeight, 0.0001)

        val high = steps[1]
        assertEquals("1mg", high.dosageGiven)
        assertEquals(1, high.weightLogCount)
        assertEquals(168.0, high.avgWeight, 0.0001)
        assertEquals(168.0, high.minWeight, 0.0001)
        assertEquals(168.0, high.maxWeight, 0.0001)
    }

    @Test
    fun `weight by dose step empty without linked weight rows`() = runBlocking {
        // Completely empty tables.
        assertTrue(analytics.weightByDoseStep().isEmpty())

        // Weight rows exist but none are linked: no phantom dose steps.
        seedWeight(180.0, null)
        assertTrue(analytics.weightByDoseStep().isEmpty())
    }
}