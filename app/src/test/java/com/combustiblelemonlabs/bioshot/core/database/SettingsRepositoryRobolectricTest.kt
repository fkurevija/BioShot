package com.combustiblelemonlabs.bioshot.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.ReminderUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Exercises the real DataStore-backed settings repository on Robolectric's Android runtime. */
@RunWith(RobolectricTestRunner::class)
class SettingsRepositoryRobolectricTest {

    private lateinit var context: Context
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runTest { clearDataStore(context) }
        repository = SettingsRepository(context)
    }

    @Test
    fun `unset preferences expose documented defaults`() = runTest {
        assertEquals(false, repository.forceDark.first())
        assertEquals(false, repository.remindersEnabled.first())
        assertEquals(CustomReminder.DEFAULT_REMINDERS, repository.customReminders.first())
        assertEquals(-1, repository.reminderHour.first())
        assertEquals(-1, repository.reminderMinute.first())
        assertEquals(JsonObject(emptyMap()), repository.exportSettingsJson())
    }

    @Test
    fun `boolean and time setters round trip through DataStore`() = runTest {
        repository.setForceDark(true)
        repository.setRemindersEnabled(true)
        repository.setReminderTime(7, 45)

        assertTrue(repository.forceDark.first())
        assertTrue(repository.remindersEnabled.first())
        assertEquals(7, repository.reminderHour.first())
        assertEquals(45, repository.reminderMinute.first())
    }

    @Test
    fun `custom reminders survive serialization and restore`() = runTest {
        val reminders = listOf(
            CustomReminder("custom_2h", 2, ReminderUnit.HOURS),
            CustomReminder("custom_3d", 3, ReminderUnit.DAYS),
        )
        repository.setCustomReminders(reminders)

        assertEquals(reminders, repository.customReminders.first())
        assertEquals(
            JsonPrimitive(Json.encodeToString(reminders)),
            repository.exportSettingsJson()["customRemindersList"],
        )
    }

    @Test
    fun `corrupt stored reminder json falls back to defaults`() = runTest {
        @Suppress("UNCHECKED_CAST")
        val dataStore = dataStore(context)
        dataStore.edit { it[stringPreferencesKey("customRemindersList")] = "{not json" }

        assertEquals(CustomReminder.DEFAULT_REMINDERS, repository.customReminders.first())
    }

    @Test
    fun `invalid stored reminder entries are skipped and valid ones kept`() = runTest {
        storeRawReminders(
            """[{"id":"ok","amount":2,"unit":"DAYS"},{"id":"","amount":1,"unit":"DAYS"},""" +
                """{"id":"neg","amount":-3,"unit":"HOURS"},{"id":"unit","amount":1,"unit":"YEARS"},"junk"]""",
        )

        assertEquals(listOf(CustomReminder("ok", 2, ReminderUnit.DAYS)), repository.customReminders.first())
    }

    @Test
    fun `stored reminder list with no valid entries falls back to defaults`() = runTest {
        storeRawReminders("""[{"id":"","amount":1,"unit":"DAYS"}]""")

        assertEquals(CustomReminder.DEFAULT_REMINDERS, repository.customReminders.first())
    }

    @Test
    fun `stored empty reminder array is a deliberate empty list`() = runTest {
        storeRawReminders("[]")

        assertTrue(repository.customReminders.first().isEmpty())
    }

    @Test
    fun `import keeps only valid reminder entries`() = runTest {
        val incoming = buildJsonObject {
            put(
                "customRemindersList",
                JsonPrimitive("""[{"id":"ok","amount":0,"unit":"MINUTES"},{"id":"bad","amount":-1,"unit":"DAYS"}]"""),
            )
        }
        repository.importSettingsJson(incoming)

        assertEquals(listOf(CustomReminder("ok", 0, ReminderUnit.MINUTES)), repository.customReminders.first())
    }

    @Test
    fun `import with an unusable reminder list leaves the stored list untouched`() = runTest {
        val kept = listOf(CustomReminder("keep", 1, ReminderUnit.DAYS))
        repository.setCustomReminders(kept)
        val incoming = buildJsonObject {
            put("customRemindersList", JsonPrimitive("""[{"id":"","amount":1,"unit":"DAYS"}]"""))
        }
        repository.importSettingsJson(incoming)

        assertEquals(kept, repository.customReminders.first())
    }

    @Test
    fun `reminder time setter rejects out-of-range values without clamping`() = runTest {
        assertTrue(repository.setReminderTime(7, 45))

        assertFalse(repository.setReminderTime(99, 0))
        assertFalse(repository.setReminderTime(24, 0))
        assertFalse(repository.setReminderTime(-1, 0))
        assertFalse(repository.setReminderTime(7, 60))
        assertFalse(repository.setReminderTime(7, -1))

        assertEquals(7, repository.reminderHour.first())
        assertEquals(45, repository.reminderMinute.first())
    }

    @Test
    fun `reminder time setter accepts the inclusive bounds`() = runTest {
        assertTrue(repository.setReminderTime(0, 0))
        assertTrue(repository.setReminderTime(23, 59))

        assertEquals(23, repository.reminderHour.first())
        assertEquals(59, repository.reminderMinute.first())
    }

    @Test
    fun `import skips out-of-range reminder hour and minute`() = runTest {
        repository.setReminderTime(7, 45)
        val incoming = buildJsonObject {
            put("reminderHour", JsonPrimitive(99))
            put("reminderMinute", JsonPrimitive(60))
        }
        repository.importSettingsJson(incoming)

        assertEquals(7, repository.reminderHour.first())
        assertEquals(45, repository.reminderMinute.first())
    }

    @Test
    fun `export emits only persisted keys and import restores them`() = runTest {
        repository.setForceDark(true)
        repository.setRemindersEnabled(true)
        repository.setReminderTime(22, 5)
        repository.setCustomReminders(listOf(CustomReminder("one", 1, ReminderUnit.DAYS)))

        val snapshot = repository.exportSettingsJson()
        assertEquals(
            setOf("forceDark", "remindersEnabled", "customRemindersList", "reminderHour", "reminderMinute"),
            snapshot.keys,
        )

        repository.setForceDark(false)
        repository.setRemindersEnabled(false)
        repository.setReminderTime(0, 0)
        repository.setCustomReminders(emptyList())

        repository.importSettingsJson(snapshot)
        assertTrue(repository.forceDark.first())
        assertTrue(repository.remindersEnabled.first())
        assertEquals(22, repository.reminderHour.first())
        assertEquals(5, repository.reminderMinute.first())
        assertEquals(listOf(CustomReminder("one", 1, ReminderUnit.DAYS)), repository.customReminders.first())
        assertEquals(snapshot, repository.exportSettingsJson())
    }

    @Test
    fun `import accepts partial snapshots and ignores unknown keys`() = runTest {
        val partial = buildJsonObject {
            put("forceDark", JsonPrimitive(true))
            put("unknownKey", JsonPrimitive("ignored"))
        }
        repository.importSettingsJson(partial)

        assertTrue(repository.forceDark.first())
        assertFalse(repository.remindersEnabled.first())
        assertEquals(-1, repository.reminderHour.first())
    }

    @Test
    fun `wrongly typed fields are skipped without aborting the rest of the import`() = runTest {
        val malformed = buildJsonObject {
            put("forceDark", JsonPrimitive("maybe"))
            put("remindersEnabled", buildJsonObject { })
            put("customRemindersList", JsonPrimitive(42))
            put("reminderHour", JsonPrimitive("soon"))
            put("reminderMinute", JsonPrimitive(30))
        }
        repository.importSettingsJson(malformed)

        assertFalse(repository.forceDark.first())
        assertFalse(repository.remindersEnabled.first())
        assertEquals(CustomReminder.DEFAULT_REMINDERS, repository.customReminders.first())
        assertEquals(-1, repository.reminderHour.first())
        assertEquals(30, repository.reminderMinute.first())
    }

    private suspend fun storeRawReminders(raw: String) {
        dataStore(context).edit { it[stringPreferencesKey("customRemindersList")] = raw }
    }

    companion object {
        /** The delegate caches one DataStore for the whole JVM, bound to the first context's
         * dataDir. Robolectric gives each test its own temporary dataDir, so rebind it here. */
        suspend fun clearDataStore(context: Context) {
            resetDelegate(context)
            dataStore(context).edit { it.clear() }
        }

        private fun resetDelegate(context: Context) {
            val holder = Class.forName("com.combustiblelemonlabs.bioshot.core.database.SettingsRepositoryKt")
            val delegateField = holder.getDeclaredField("bioshotDataStore\$delegate")
            delegateField.isAccessible = true
            val delegate = delegateField.get(null)
            val instanceField = delegate.javaClass.getDeclaredField("INSTANCE")
            instanceField.isAccessible = true
            instanceField.set(delegate, null)
            dataStore(context)
        }

        @Suppress("UNCHECKED_CAST")
        private fun dataStore(context: Context): DataStore<Preferences> {
            val holder = Class.forName("com.combustiblelemonlabs.bioshot.core.database.SettingsRepositoryKt")
            val getter = holder.getDeclaredMethod("getBioshotDataStore", Context::class.java)
            getter.isAccessible = true
            return getter.invoke(null, context) as DataStore<Preferences>
        }
    }
}
