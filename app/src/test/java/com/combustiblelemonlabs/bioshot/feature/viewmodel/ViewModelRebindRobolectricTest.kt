package com.combustiblelemonlabs.bioshot.feature.viewmodel

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.robolectric.RobolectricTestRunner
import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies that reset rebinds the ViewModel's exposed StateFlows to the new repository holder. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ViewModelRebindRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        BioShotDatabase.recreateDatabase(context)
    }

    @After
    fun tearDown() {
        BioShotDatabase.recreateDatabase(context)
        Dispatchers.resetMain()
    }

    @Test
    fun resetRebindsVisibleStateToTheNewDatabase() = runBlocking {
        val viewModel = BioShotViewModel(context.applicationContext as Application)
        assertNull(viewModel.migrationError.value)

        // stateIn uses WhileSubscribed: an active collector is required for the flow to update.
        val collector = launch { viewModel.medications.collect { } }
        try {
            viewModel.insertMedication("Before", "10mg", ScheduleType.WEEKLY, 7, DeviceType.PEN, null)
            val before = waitFor(viewModel.medications) { it.any { med -> med.name == "Before" } }
            assertEquals(1, before.size)

            viewModel.resetDatabase()
            val cleared = waitFor(viewModel.medications) { it.isEmpty() }
            assertTrue(cleared.isEmpty())

            viewModel.insertMedication("After", "20mg", ScheduleType.DAILY, 1, DeviceType.SYRINGE, null)
            val rebound = waitFor(viewModel.medications) { it.any { med -> med.name == "After" } }
            assertEquals(1, rebound.size)
            assertEquals("After", rebound.first().name)
        } finally {
            collector.cancel()
            // Clear the VM's scope so its collector coroutines don't linger on the shared
            // DB_NAME database and poison whichever test class runs next.
            viewModel.viewModelScope.cancel()
        }
    }

    private suspend fun <T> waitFor(flow: StateFlow<T>, predicate: (T) -> Boolean): T = withTimeout(10_000) {
        while (!predicate(flow.value)) delay(20)
        flow.value
    }
}
