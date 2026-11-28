package com.combustiblelemonlabs.bioshot.core.usecase

import android.content.Context
import com.combustiblelemonlabs.bioshot.core.database.BackupCoordinator
import java.io.File

/** Production bridge from the use cases to the shared BackupCoordinator in core/database. */
class BackupCoordinatorAdapter(
    private val context: Context,
) : BackupCoordinatorClient {
    override suspend fun exportJson(): String = BackupCoordinator.exportJson(context)

    override suspend fun exportBackupFile(): File = BackupCoordinator.exportBackupFile(context)

    override suspend fun importJson(json: String, strategy: BackupConflictStrategy): Result<Unit> =
        BackupCoordinator.importJson(context, json, strategy.toCoordinatorStrategy())

    private fun BackupConflictStrategy.toCoordinatorStrategy() = when (this) {
        BackupConflictStrategy.OVERWRITE -> BackupCoordinator.ConflictStrategy.OVERWRITE
        BackupConflictStrategy.MERGE -> BackupCoordinator.ConflictStrategy.MERGE
        BackupConflictStrategy.SKIP -> BackupCoordinator.ConflictStrategy.SKIP
    }
}
