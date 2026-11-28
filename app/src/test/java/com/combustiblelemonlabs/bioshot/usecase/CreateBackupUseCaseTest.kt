package com.combustiblelemonlabs.bioshot.usecase

import com.combustiblelemonlabs.bioshot.core.usecase.CreateBackupUseCase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CreateBackupUseCaseTest {

    @Test
    fun returnsCoordinatorBackupFile() = runTest {
        val client = FakeBackupCoordinatorClient().apply {
            exportedFile = File("backup/bioshot.json")
        }

        val result = CreateBackupUseCase(client)()

        assertTrue(result.isSuccess)
        assertSame(client.exportedFile, result.getOrNull())
    }

    @Test
    fun propagatesCoordinatorFailure() = runTest {
        val failure = IllegalStateException("no space left")
        val client = FakeBackupCoordinatorClient().apply { exportFileFailure = failure }

        val result = CreateBackupUseCase(client)()

        assertTrue(result.isFailure)
        assertEquals(failure, result.exceptionOrNull())
    }
}
