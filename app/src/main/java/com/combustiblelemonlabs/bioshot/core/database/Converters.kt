package com.combustiblelemonlabs.bioshot.core.database

import android.util.Log
import androidx.room.TypeConverter
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Room converters. A stored value that no longer matches the current enum names or JSON shape
 * never throws and never becomes a plausible default: an unrecognised enum name maps to the
 * explicit UNKNOWN constant, and corrupt JSON decodes to an empty list. Every fallback reports the
 * raw stored value (truncated) through [onFallback], which logs at Warn level by default.
 * Room's non-null entity fields rule out returning null here.
 */
class Converters(
    private val onFallback: (String) -> Unit = { message -> Log.w(TAG, message) },
) {
    @TypeConverter
    fun fromInjectionSite(value: InjectionSite): String = value.name

    @TypeConverter
    fun toInjectionSite(value: String): InjectionSite =
        enumOrUnknown(value, InjectionSite.UNKNOWN, "InjectionSite")

    @TypeConverter
    fun fromDeviceType(value: DeviceType): String = value.name

    @TypeConverter
    fun toDeviceType(value: String): DeviceType =
        enumOrUnknown(value, DeviceType.UNKNOWN, "DeviceType")

    @TypeConverter
    fun fromScheduleType(value: ScheduleType): String = value.name

    /** UNKNOWN is never scheduled automatically, the same as AS_NEEDED. */
    @TypeConverter
    fun toScheduleType(value: String): ScheduleType =
        enumOrUnknown(value, ScheduleType.UNKNOWN, "ScheduleType")

    /**
     * Single converter pair shared by any `List<String>` Room field (injection_logs.side_effects
     * and symptom_entries.tags). Room matches converters by input/output type pair.
     */
    @TypeConverter
    fun fromSideEffects(list: List<String>): String = Json.encodeToString(list)

    @TypeConverter
    fun toSideEffects(json: String): List<String> =
        try {
            Json.decodeFromString<List<String>>(json)
        } catch (e: SerializationException) {
            onFallback("Corrupt list JSON (${e.message}); decoded as empty. Raw: ${json.take(MAX_LOGGED_LENGTH)}")
            emptyList()
        }

    private inline fun <reified E : Enum<E>> enumOrUnknown(value: String, unknown: E, typeName: String): E =
        enumValues<E>().firstOrNull { it.name == value } ?: run {
            onFallback("Unknown $typeName '${value.take(MAX_LOGGED_LENGTH)}' in database; mapped to UNKNOWN")
            unknown
        }

    private companion object {
        const val TAG = "BioShotConverters"
        const val MAX_LOGGED_LENGTH = 80
    }
}
