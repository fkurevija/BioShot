package com.combustiblelemonlabs.bioshot.core.usecase

import java.io.File

/** Strategies supported by the backup import use case. */
enum class BackupConflictStrategy { OVERWRITE, MERGE, SKIP }

/**
 * Testable boundary over the JSON backup coordinator. The production adapter delegates to
 * `BackupCoordinator`; unit tests supply an in-memory fake.
 */
interface BackupCoordinatorClient {
    suspend fun exportJson(): String
    suspend fun exportBackupFile(): File
    suspend fun importJson(json: String, strategy: BackupConflictStrategy): Result<Unit>
}
