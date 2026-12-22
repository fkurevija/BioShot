package com.combustiblelemonlabs.bioshot.core.database

import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvertersTest {

    private val logged = mutableListOf<String>()
    private val converters = Converters(onFallback = { logged += it })

    @Test
    fun sideEffectsRoundTrip() {
        val original = listOf("nausea", "headache", "fatigue")
        val serialized = converters.fromSideEffects(original)
        val deserialized = converters.toSideEffects(serialized)
        assertEquals(original, deserialized)
    }

    @Test
    fun enumNamesRoundTripForEveryConstant() {
        InjectionSite.entries.forEach { assertEquals(it, converters.toInjectionSite(converters.fromInjectionSite(it))) }
        DeviceType.entries.forEach { assertEquals(it, converters.toDeviceType(converters.fromDeviceType(it))) }
        ScheduleType.entries.forEach { assertEquals(it, converters.toScheduleType(converters.fromScheduleType(it))) }
    }

    @Test
    fun unknownEnumNamesMapToUnknownInsteadOfPlausibleDefaults() {
        assertEquals(InjectionSite.UNKNOWN, converters.toInjectionSite("NOT_A_SITE"))
        assertEquals(DeviceType.UNKNOWN, converters.toDeviceType(""))
        assertEquals(ScheduleType.UNKNOWN, converters.toScheduleType("weekly-ish"))
    }

    @Test
    fun unknownEnumFallbacksLogTheRawStoredValue() {
        converters.toInjectionSite("NOT_A_SITE")
        converters.toDeviceType("")
        converters.toScheduleType("weekly-ish")

        assertEquals(3, logged.size)
        assertTrue(logged[0].contains("'NOT_A_SITE'"))
        assertTrue(logged[2].contains("'weekly-ish'"))
    }

    @Test
    fun knownEnumNamesDoNotLogFallbacks() {
        converters.toInjectionSite("ARM_LEFT")
        converters.toDeviceType("PEN")
        converters.toScheduleType("CUSTOM")
        assertTrue(logged.isEmpty())
    }

    @Test
    fun corruptSideEffectsJsonDecodesToEmptyListAndLogsRawValue() {
        assertTrue(converters.toSideEffects("{not json").isEmpty())
        assertTrue(converters.toSideEffects("null").isEmpty())
        assertTrue(converters.toSideEffects("").isEmpty())

        assertEquals(3, logged.size)
        assertTrue(logged[0].contains("{not json"))
    }

    @Test
    fun emptySideEffectsRoundTrip() {
        val original: List<String> = emptyList<String>()
        val serialized = converters.fromSideEffects(original)
        val deserialized = converters.toSideEffects(serialized)
        assertTrue(deserialized.isEmpty())
    }
}

