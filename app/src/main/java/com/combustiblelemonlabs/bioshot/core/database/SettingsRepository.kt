package com.combustiblelemonlabs.bioshot.core.database

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull

private val Context.bioshotDataStore: DataStore<Preferences> by preferencesDataStore(name = "bioshot_settings")

private const val SETTINGS_TAG = "BioShotSettings"
private val HOUR_RANGE = 0..23
private val MINUTE_RANGE = 0..59

/**
 * Repository over DataStore preferences for app settings (dark theme, reminder preferences, notification time).
 */
class SettingsRepository(private val context: Context) : SettingsSnapshotStore {

    private val dataStore = context.bioshotDataStore

    private val forceDarkKey = booleanPreferencesKey("forceDark")
    private val remindersEnabledKey = booleanPreferencesKey("remindersEnabled")
    private val customRemindersListKey = stringPreferencesKey("customRemindersList")
    private val reminderHourKey = intPreferencesKey("reminderHour")
    private val reminderMinuteKey = intPreferencesKey("reminderMinute")

    val forceDark: Flow<Boolean> = dataStore.data.map { prefs: Preferences ->
        prefs[forceDarkKey] ?: false
    }

    val remindersEnabled: Flow<Boolean> = dataStore.data.map { prefs: Preferences ->
        // Defaults to false: reminders are opt-in. The user must toggle "Injection Reminders"
        // on in Settings before any WorkManager notification jobs are enqueued.
        prefs[remindersEnabledKey] ?: false
    }

    val customReminders: Flow<List<CustomReminder>> = dataStore.data.map { prefs: Preferences ->
        val jsonStr = prefs[customRemindersListKey]
        if (!jsonStr.isNullOrBlank()) {
            decodeValidReminders(jsonStr) ?: CustomReminder.DEFAULT_REMINDERS
        } else {
            CustomReminder.DEFAULT_REMINDERS
        }
    }

    val reminderHour: Flow<Int> = dataStore.data.map { prefs: Preferences ->
        prefs[reminderHourKey] ?: -1
    }

    val reminderMinute: Flow<Int> = dataStore.data.map { prefs: Preferences ->
        prefs[reminderMinuteKey] ?: -1
    }

    suspend fun setForceDark(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[forceDarkKey] = enabled
        }
    }

    suspend fun setRemindersEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[remindersEnabledKey] = enabled
        }
    }

    suspend fun setCustomReminders(reminders: List<CustomReminder>) {
        dataStore.edit { prefs ->
            val jsonStr = Json.encodeToString(reminders)
            prefs[customRemindersListKey] = jsonStr
        }
    }

    /**
     * Persists a reminder time. Out-of-range values (hour 0-23, minute 0-59) are rejected, never
     * clamped. Returns false when nothing was saved.
     */
    suspend fun setReminderTime(hour: Int, minute: Int): Boolean {
        if (hour !in HOUR_RANGE || minute !in MINUTE_RANGE) {
            Log.w(SETTINGS_TAG, "Rejected reminder time $hour:$minute")
            return false
        }
        dataStore.edit { prefs ->
            prefs[reminderHourKey] = hour
            prefs[reminderMinuteKey] = minute
        }
        return true
    }

    /** Raw settings snapshot for backup/restore. Only persisted keys are emitted. */
    override suspend fun exportSettingsJson(): JsonObject {
        val prefs = dataStore.data.first()
        return buildJsonObject {
            prefs[forceDarkKey]?.let { put("forceDark", JsonPrimitive(it)) }
            prefs[remindersEnabledKey]?.let { put("remindersEnabled", JsonPrimitive(it)) }
            prefs[customRemindersListKey]?.let { put("customRemindersList", JsonPrimitive(it)) }
            prefs[reminderHourKey]?.let { put("reminderHour", JsonPrimitive(it)) }
            prefs[reminderMinuteKey]?.let { put("reminderMinute", JsonPrimitive(it)) }
        }
    }

    /**
     * Restores a settings snapshot. Each field is applied independently: a missing, malformed,
     * or wrongly typed value is skipped and never aborts the rest of the import.
     */
    override suspend fun importSettingsJson(settings: JsonObject) {
        dataStore.edit { prefs ->
            primitive(settings, "forceDark")?.booleanOrNull?.let { prefs[forceDarkKey] = it }
            primitive(settings, "remindersEnabled")?.booleanOrNull?.let { prefs[remindersEnabledKey] = it }
            primitive(settings, "customRemindersList")?.takeIf { it.isString }?.let { element ->
                // Store only the entries that pass validation; an unusable list leaves the stored one untouched.
                decodeValidReminders(element.content)?.let {
                    prefs[customRemindersListKey] = Json.encodeToString(it)
                }
            }
            primitive(settings, "reminderHour")?.intOrNull?.takeIf { it in HOUR_RANGE }?.let { prefs[reminderHourKey] = it }
            primitive(settings, "reminderMinute")?.intOrNull?.takeIf { it in MINUTE_RANGE }?.let { prefs[reminderMinuteKey] = it }
        }
    }

    /**
     * Decodes a stored reminder list entry by entry, so one bad entry cannot discard the rest.
     * Returns null when the value is unusable as a whole: not a JSON array, or non-empty with no
     * valid entries. An empty array is a valid, deliberate empty list.
     */
    private fun decodeValidReminders(raw: String): List<CustomReminder>? {
        val array = try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: SerializationException) {
            null
        }
        if (array == null) {
            Log.w(SETTINGS_TAG, "customRemindersList is not a JSON array; ignoring stored value")
            return null
        }
        val valid = array.mapNotNull { decodeReminderOrNull(it) }
        if (valid.size < array.size) {
            Log.w(SETTINGS_TAG, "Skipped ${array.size - valid.size} invalid customRemindersList entries")
        }
        if (array.isNotEmpty() && valid.isEmpty()) return null
        return valid
    }

    /** An entry is valid when it decodes, has a non-blank id, and has a non-negative amount. */
    private fun decodeReminderOrNull(element: JsonElement): CustomReminder? {
        val reminder = try {
            Json.decodeFromJsonElement<CustomReminder>(element)
        } catch (_: SerializationException) {
            return null
        }
        return reminder.takeIf { it.id.isNotBlank() && it.amount >= 0 }
    }

    /** Returns the field as a primitive, or null when it is absent or an object/array. */
    private fun primitive(settings: JsonObject, key: String): JsonPrimitive? =
        settings[key] as? JsonPrimitive
}
