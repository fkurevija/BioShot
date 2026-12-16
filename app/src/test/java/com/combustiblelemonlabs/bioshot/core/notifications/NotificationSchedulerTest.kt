package com.combustiblelemonlabs.bioshot.core.notifications

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic notification-id and reminder-formatting behaviour, no Android runtime needed. */
class NotificationSchedulerTest {

    @Test
    fun `notification id is stable and positive for the same medication and reminder`() {
        val first = NotificationScheduler.notificationIdFor(42L, "default_1d")
        val again = NotificationScheduler.notificationIdFor(42L, "default_1d")
        assertEquals(first, again)
        assertTrue(first > 0)
        assertTrue(first <= Int.MAX_VALUE)
    }

    @Test
    fun `notification id is never zero and differs across distinct medication reminder pairs`() {
        val id = NotificationScheduler.notificationIdFor(0L, "")
        assertTrue(id > 0)
        assertTrue(id <= Int.MAX_VALUE)
        // A different pair must get a different id
        assertNotEquals(id, NotificationScheduler.notificationIdFor(1L, "other"))
    }

    @Test
    fun `notification ids are unique per distinct medication-reminder pair`() {
        val cases = listOf(
            1L to "r1",
            7L to "default_1w",
            -3L to "id with spaces",
            Long.MAX_VALUE to "large",
        )
        val ids = cases.map { (medicationId, reminderId) ->
            NotificationScheduler.notificationIdFor(medicationId, reminderId)
        }
        // All ids must be distinct
        assertEquals(cases.size, ids.distinct().size)
        // All ids must be positive
        ids.forEach { assertTrue(it > 0) }
    }

    @Test
    fun `notification ids separate medications and reminders`() {
        assertNotEquals(
            NotificationScheduler.notificationIdFor(1L, "r1"),
            NotificationScheduler.notificationIdFor(2L, "r1"),
        )
        assertNotEquals(
            NotificationScheduler.notificationIdFor(1L, "r1"),
            NotificationScheduler.notificationIdFor(1L, "r2"),
        )
        val ids = (1L..20L).flatMap { id -> listOf("a", "b", "c").map { NotificationScheduler.notificationIdFor(id, it) } }
        assertEquals(60, ids.distinct().size)
    }

    @Test
    fun `reminder units expose singular and plural labels`() {
        assertEquals(
            listOf("minute" to "minutes", "hour" to "hours", "day" to "days", "week" to "weeks"),
            ReminderUnit.entries.map { it.labelSingular to it.labelPlural },
        )
        ReminderUnit.entries.forEach { assertEquals(it, ReminderUnit.valueOf(it.name)) }
    }

    @Test
    fun `offsets scale linearly and negative amounts keep the signed offset`() {
        assertEquals(180_000L, CustomReminder(amount = 3, unit = ReminderUnit.MINUTES).offsetMs)
        assertEquals(10_800_000L, CustomReminder(amount = 3, unit = ReminderUnit.HOURS).offsetMs)
        assertEquals(259_200_000L, CustomReminder(amount = 3, unit = ReminderUnit.DAYS).offsetMs)
        assertEquals(1_814_400_000L, CustomReminder(amount = 3, unit = ReminderUnit.WEEKS).offsetMs)
        assertEquals(0L, CustomReminder(amount = 0, unit = ReminderUnit.WEEKS).offsetMs)
        assertEquals(-60_000L, CustomReminder(amount = -1, unit = ReminderUnit.MINUTES).offsetMs)
    }

    @Test
    fun `labels distinguish singular plural and the days special case`() {
        val twoDays = CustomReminder(amount = 2, unit = ReminderUnit.DAYS)
        assertEquals("2 days before", twoDays.getFormattedLabel())
        assertEquals("is due in 2 days", twoDays.getNotificationTextLabel())

        val oneDay = CustomReminder(amount = 1, unit = ReminderUnit.DAYS)
        assertEquals("1 day before", oneDay.getFormattedLabel())
        assertEquals("is due tomorrow", oneDay.getNotificationTextLabel())

        val twoWeeks = CustomReminder(amount = 2, unit = ReminderUnit.WEEKS)
        assertEquals("2 weeks before", twoWeeks.getFormattedLabel())
        assertEquals("is due in 2 weeks", twoWeeks.getNotificationTextLabel())

        val oneWeek = CustomReminder(amount = 1, unit = ReminderUnit.WEEKS)
        assertEquals("1 week before", oneWeek.getFormattedLabel())
        assertEquals("is due in 1 week", oneWeek.getNotificationTextLabel())

        val twoHours = CustomReminder(amount = 2, unit = ReminderUnit.HOURS)
        assertEquals("2 hours before", twoHours.getFormattedLabel())
        assertEquals("is due in 2 hours", twoHours.getNotificationTextLabel())

        val twoMinutes = CustomReminder(amount = 2, unit = ReminderUnit.MINUTES)
        assertEquals("2 minutes before", twoMinutes.getFormattedLabel())
        assertEquals("is due in 2 minutes", twoMinutes.getNotificationTextLabel())

        val now = CustomReminder(amount = 0, unit = ReminderUnit.DAYS)
        assertEquals("At time of injection", now.getFormattedLabel())
        assertEquals("is due now", now.getNotificationTextLabel())
    }

    @Test
    fun `default reminders are one day and one week before with stable ids`() {
        val defaults = CustomReminder.DEFAULT_REMINDERS
        assertEquals(2, defaults.size)
        assertEquals("default_1d", defaults[0].id)
        assertEquals(1, defaults[0].amount)
        assertEquals(ReminderUnit.DAYS, defaults[0].unit)
        assertEquals(86_400_000L, defaults[0].offsetMs)
        assertEquals("default_1w", defaults[1].id)
        assertEquals(1, defaults[1].amount)
        assertEquals(ReminderUnit.WEEKS, defaults[1].unit)
        assertEquals(604_800_000L, defaults[1].offsetMs)

        val encoded = Json.encodeToString(defaults)
        assertEquals(defaults, Json.decodeFromString<List<CustomReminder>>(encoded))
    }
}
