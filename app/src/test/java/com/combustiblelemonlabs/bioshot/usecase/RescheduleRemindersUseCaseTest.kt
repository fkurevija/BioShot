package com.combustiblelemonlabs.bioshot.usecase

import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.ReminderUnit
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduleRequest
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduler
import com.combustiblelemonlabs.bioshot.core.usecase.RescheduleRemindersUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class RescheduleRemindersUseCaseTest {
    private class FakeScheduler : ReminderScheduler {
        val requests = mutableListOf<ReminderScheduleRequest>()
        var cancels = 0

        override fun scheduleReminders(request: ReminderScheduleRequest) {
            requests += request
        }

        override fun cancelAll() {
            cancels++
        }
    }

    private val reminders = listOf(CustomReminder(id = "r1", amount = 1, unit = ReminderUnit.DAYS))
    private val base = 1_700_000_000_000L

    private fun medication(id: Long, name: String, createdAt: Long = base) = MedicationEntity(
        id = id,
        name = name,
        dosage = "40 mg",
        frequency = ScheduleType.WEEKLY,
        deviceType = DeviceType.PEN,
        createdAt = createdAt,
    )

    private fun log(medicationId: Long, timestamp: Long) = InjectionLogEntity(
        medicationId = medicationId,
        timestamp = timestamp,
        site = InjectionSite.ABDOMEN_LEFT,
        dosageGiven = "40 mg",
    )

    private fun plusDays(timestamp: Long, days: Int) = Calendar.getInstance().apply {
        timeInMillis = timestamp
        add(Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    @Test
    fun requestsCarryTheEnabledPreferenceToTheScheduler() {
        val scheduler = FakeScheduler()

        RescheduleRemindersUseCase(scheduler).invoke(
            medications = listOf(medication(1L, "Humira")),
            injectionLogs = emptyList(),
            remindersEnabled = true,
            reminders = reminders,
        )

        assertTrue(scheduler.requests.isNotEmpty())
        assertTrue(scheduler.requests.all { it.remindersEnabled })
    }

    @Test
    fun schedulesEveryMedicationFromItsOwnNewestLog() {
        val scheduler = FakeScheduler()
        val newestForFirst = plusDays(base, 7)
        val newestForSecond = plusDays(base, 3)

        RescheduleRemindersUseCase(scheduler).invoke(
            medications = listOf(medication(1L, "Humira"), medication(2L, "Ozempic")),
            injectionLogs = listOf(
                log(1L, base),
                log(1L, newestForFirst),
                log(2L, newestForSecond),
            ),
            remindersEnabled = true,
            reminders = reminders,
            preferredHour = 9,
            preferredMinute = 30,
        )

        assertEquals(1, scheduler.cancels)
        assertEquals(2, scheduler.requests.size)
        assertEquals(1L, scheduler.requests[0].medicationId)
        assertEquals(plusDays(newestForFirst, 7), scheduler.requests[0].nextDoseTimeMs)
        assertEquals("Humira", scheduler.requests[0].medicationName)
        assertEquals(2L, scheduler.requests[1].medicationId)
        assertEquals(plusDays(newestForSecond, 7), scheduler.requests[1].nextDoseTimeMs)
        assertEquals("Ozempic", scheduler.requests[1].medicationName)
        assertEquals(9, scheduler.requests[0].preferredHour)
        assertEquals(30, scheduler.requests[0].preferredMinute)
        assertEquals(reminders, scheduler.requests[0].reminders)
    }

    @Test
    fun fallsBackToMedicationCreationDateWithoutLogs() {
        val scheduler = FakeScheduler()
        val createdAt = plusDays(base, -10)

        RescheduleRemindersUseCase(scheduler).invoke(
            medications = listOf(medication(5L, "Enbrel", createdAt)),
            injectionLogs = emptyList(),
            remindersEnabled = true,
            reminders = reminders,
        )

        assertEquals(1, scheduler.requests.size)
        assertEquals(plusDays(createdAt, 7), scheduler.requests.single().nextDoseTimeMs)
    }

    @Test
    fun disabledRemindersOnlyCancelStaleWork() {
        val scheduler = FakeScheduler()

        RescheduleRemindersUseCase(scheduler).invoke(
            medications = listOf(medication(1L, "Humira")),
            injectionLogs = listOf(log(1L, base)),
            remindersEnabled = false,
            reminders = reminders,
        )

        assertEquals(1, scheduler.cancels)
        assertTrue(scheduler.requests.isEmpty())
    }

    @Test
    fun emptyReminderListOnlyCancelsStaleWork() {
        val scheduler = FakeScheduler()

        RescheduleRemindersUseCase(scheduler).invoke(
            medications = listOf(medication(1L, "Humira")),
            injectionLogs = emptyList(),
            remindersEnabled = true,
            reminders = emptyList(),
        )

        assertEquals(1, scheduler.cancels)
        assertTrue(scheduler.requests.isEmpty())
    }

    @Test
    fun customIntervalIsAppliedPerMedication() {
        val scheduler = FakeScheduler()
        val customMedication = medication(3L, "Custom").copy(
            frequency = ScheduleType.CUSTOM,
            customIntervalDays = 10,
        )

        RescheduleRemindersUseCase(scheduler).invoke(
            medications = listOf(customMedication),
            injectionLogs = listOf(log(3L, base)),
            remindersEnabled = true,
            reminders = reminders,
        )

        assertEquals(plusDays(base, 10), scheduler.requests.single().nextDoseTimeMs)
    }
}
