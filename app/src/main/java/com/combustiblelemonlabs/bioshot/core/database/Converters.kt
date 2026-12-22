package com.combustiblelemonlabs.bioshot.core.database

import androidx.room.TypeConverter
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Room converters. Stored values that no longer match the current enum names or JSON shape
 * fall back to a safe default instead of throwing, so one bad row cannot crash every query
 * that touches its table. Room's non-null entity fields rule out returning null here.
 */
class Converters {
    @TypeConverter
    fun fromInjectionSite(value: InjectionSite): String = value.name

    @TypeConverter
    fun toInjectionSite(value: String): InjectionSite =
        enumOrDefault(value, default = InjectionSite.ABDOMEN_LEFT)

    @TypeConverter
    fun fromDeviceType(value: DeviceType): String = value.name

    @TypeConverter
    fun toDeviceType(value: String): DeviceType =
        enumOrDefault(value, default = DeviceType.AUTO_INJECTOR)

    @TypeConverter
    fun fromScheduleType(value: ScheduleType): String = value.name

    /** AS_NEEDED is the conservative fallback: it never implies an automatic schedule. */
    @TypeConverter
    fun toScheduleType(value: String): ScheduleType =
        enumOrDefault(value, default = ScheduleType.AS_NEEDED)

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
        } catch (_: SerializationException) {
            emptyList()
        }

    private inline fun <reified E : Enum<E>> enumOrDefault(value: String, default: E): E =
        enumValues<E>().firstOrNull { it.name == value } ?: default
}
