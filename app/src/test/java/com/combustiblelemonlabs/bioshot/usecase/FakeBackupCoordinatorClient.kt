package com.combustiblelemonlabs.bioshot.usecase

import com.combustiblelemonlabs.bioshot.core.usecase.BackupConflictStrategy
import com.combustiblelemonlabs.bioshot.core.usecase.BackupCoordinatorClient
import java.io.File

class FakeBackupCoordinatorClient : BackupCoordinatorClient {
    val imports = mutableListOf<Pair<String, BackupConflictStrategy>>()
    var snapshot: String = """{"tables":{}}"""
    var importFailure: Exception? = null
    var exportFailure: Exception? = null
    var exportFileFailure: Exception? = null
    var exportedFile: File = File("fake-backup.json")

    override suspend fun exportJson(): String {
        exportFailure?.let { throw it }
        return snapshot
    }

    override suspend fun exportBackupFile(): File {
        exportFileFailure?.let { throw it }
        return exportedFile
    }

    override suspend fun importJson(json: String, strategy: BackupConflictStrategy): Result<Unit> {
        imports += json to strategy
        return importFailure?.let { Result.failure(it) } ?: Result.success(Unit)
    }
}
