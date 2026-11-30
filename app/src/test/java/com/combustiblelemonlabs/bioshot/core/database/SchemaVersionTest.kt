package com.combustiblelemonlabs.bioshot.core.database

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The backup gate must read Room's declared version instead of a second hand-maintained literal. */
class SchemaVersionTest {
    @Test
    fun `backup gate shares Room's declared schema version`() {
        assertEquals(4, DatabaseSchema.VERSION)
        assertEquals(DatabaseSchema.VERSION, BackupCoordinator.SCHEMA_VERSION)
        val schemaDir = File("schemas/com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase")
            .takeIf { it.exists() }
            ?: File("app/schemas/com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase")
        val versions = schemaDir.listFiles()
            ?.map { it.nameWithoutExtension.toIntOrNull() }
            ?.filterNotNull()
            ?: error("No Room schema files exported for BioShotDatabase")
        assertEquals("Room's declared schema version must match the shared constant",
            DatabaseSchema.VERSION, versions.maxOrNull())
    }
}
