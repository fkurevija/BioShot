package com.combustiblelemonlabs.bioshot.usecase

import com.combustiblelemonlabs.bioshot.core.usecase.BackupConflictStrategy
import com.combustiblelemonlabs.bioshot.core.usecase.ImportBackupUseCase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportBackupUseCaseTest {
    private val backupJson = """{"schemaVersion":4,"tables":{"medications":[],"injection_logs":[]}}"""

    @Test
    fun overwriteStrategyIsForwarded() = runTest {
        val client = FakeBackupCoordinatorClient()
        val result = ImportBackupUseCase(client)(backupJson, BackupConflictStrategy.OVERWRITE)

        assertTrue(result.isSuccess)
        assertEquals(listOf(backupJson to BackupConflictStrategy.OVERWRITE), client.imports)
    }

    @Test
    fun mergeStrategyIsForwarded() = runTest {
        val client = FakeBackupCoordinatorClient()
        val result = ImportBackupUseCase(client)(backupJson, BackupConflictStrategy.MERGE)

        assertTrue(result.isSuccess)
        assertEquals(listOf(backupJson to BackupConflictStrategy.MERGE), client.imports)
    }

    @Test
    fun skipStrategyIsForwarded() = runTest {
        val client = FakeBackupCoordinatorClient()
        val result = ImportBackupUseCase(client)(backupJson, BackupConflictStrategy.SKIP)

        assertTrue(result.isSuccess)
        assertEquals(listOf(backupJson to BackupConflictStrategy.SKIP), client.imports)
    }

    @Test
    fun corruptImportIsRejectedWithoutTouchingData() = runTest {
        val malformed = listOf(
            "not json at all",
            """{"tables": """,
            """{"schemaVersion":4,"tables":[]}""",
        )

        malformed.forEach { json ->
            val client = FakeBackupCoordinatorClient()
            val result = ImportBackupUseCase(client)(json, BackupConflictStrategy.MERGE)

            assertTrue(result.isFailure)
            assertTrue(client.imports.isEmpty())
        }
    }

    @Test
    fun failedImportRestoresPreImportSnapshotWithOverwrite() = runTest {
        val client = FakeBackupCoordinatorClient().apply {
            snapshot = """{"tables":{"medications":[]}}"""
            importFailure = IllegalStateException("disk full")
        }

        val result = ImportBackupUseCase(client)(backupJson, BackupConflictStrategy.OVERWRITE)

        assertTrue(result.isFailure)
        assertEquals(2, client.imports.size)
        assertEquals(backupJson to BackupConflictStrategy.OVERWRITE, client.imports[0])
        assertEquals(client.snapshot to BackupConflictStrategy.OVERWRITE, client.imports[1])
    }

    @Test
    fun failedSnapshotDoesNotBlockImport() = runTest {
        val client = FakeBackupCoordinatorClient().apply {
            exportFailure = IllegalStateException("cannot export")
        }

        val result = ImportBackupUseCase(client)(backupJson, BackupConflictStrategy.SKIP)

        assertTrue(result.isSuccess)
        assertEquals(listOf(backupJson to BackupConflictStrategy.SKIP), client.imports)
    }
}
