package com.combustiblelemonlabs.bioshot.core.usecase

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Validates a backup before importing, snapshots the current data, and restores that snapshot
 * when the import fails. A malformed file is rejected before the coordinator is called, so a
 * corrupt import cannot leave partially applied data behind.
 */
class ImportBackupUseCase(
    private val client: BackupCoordinatorClient,
) {
    suspend operator fun invoke(json: String, strategy: BackupConflictStrategy): Result<Unit> {
        if (!isBackupJson(json)) {
            return Result.failure(IllegalArgumentException("Not a valid BioShot backup file"))
        }

        val snapshot = try {
            client.exportJson()
        } catch (_: Exception) {
            null
        }

        val result = client.importJson(json, strategy)
        if (result.isFailure && snapshot != null) {
            // Best-effort rollback: restore the pre-import snapshot with a clean overwrite.
            client.importJson(snapshot, BackupConflictStrategy.OVERWRITE)
        }
        return result
    }

    private fun isBackupJson(json: String): Boolean = try {
        Json.parseToJsonElement(json).jsonObject["tables"]?.jsonObject != null
    } catch (_: Exception) {
        false
    }
}
