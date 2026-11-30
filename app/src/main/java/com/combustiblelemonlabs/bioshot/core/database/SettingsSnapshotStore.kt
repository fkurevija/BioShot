package com.combustiblelemonlabs.bioshot.core.database

import kotlinx.serialization.json.JsonObject

/**
 * The settings half of a full backup. Extracted from [SettingsRepository] so a restore can capture
 * and roll back both stores behind one injectable boundary.
 */
interface SettingsSnapshotStore {
    suspend fun exportSettingsJson(): JsonObject
    suspend fun importSettingsJson(settings: JsonObject)
}
