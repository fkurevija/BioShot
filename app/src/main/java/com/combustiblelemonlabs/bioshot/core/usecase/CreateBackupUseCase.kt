package com.combustiblelemonlabs.bioshot.core.usecase

import java.io.File

/** Creates an exportable backup file through the coordinator. */
class CreateBackupUseCase(
    private val client: BackupCoordinatorClient,
) {
    suspend operator fun invoke(): Result<File> = try {
        Result.success(client.exportBackupFile())
    } catch (e: Exception) {
        Result.failure(e)
    }
}
