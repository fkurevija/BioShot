package com.combustiblelemonlabs.bioshot.core.database

import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.model.SymptomKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM-only behaviour of the Room type converters and backup helpers. */
class PureDatabaseHelpersTest {

    private val converters = Converters()

    @Test
    fun `enum converters round trip every stored value`() {
        InjectionSite.entries.forEach { site ->
            val stored = converters.fromInjectionSite(site)
            assertEquals(site.name, stored)
            assertEquals(site, converters.toInjectionSite(stored))
        }
        DeviceType.entries.forEach { device ->
            val stored = converters.fromDeviceType(device)
            assertEquals(device.name, stored)
            assertEquals(device, converters.toDeviceType(stored))
        }
        ScheduleType.entries.forEach { schedule ->
            val stored = converters.fromScheduleType(schedule)
            assertEquals(schedule.name, stored)
            assertEquals(schedule, converters.toScheduleType(stored))
        }
        AdministrationKind.entries.forEach { kind ->
            val stored = converters.fromAdministrationKind(kind)
            assertEquals(kind.name, stored)
            assertEquals(kind, converters.toAdministrationKind(stored))
        }
        SymptomKind.entries.forEach { kind ->
            val stored = converters.fromSymptomKind(kind)
            assertEquals(kind.name, stored)
            assertEquals(kind, converters.toSymptomKind(stored))
        }
    }

    @Test
    fun `every enum converter falls back to its default on corrupt stored values`() {
        // One corrupt row must not crash every query on its table: Room's built-in
        // valueOf converter would throw IllegalArgumentException instead of falling back.
        assertEquals(InjectionSite.ABDOMEN_LEFT, converters.toInjectionSite("NOT_A_SITE"))
        assertEquals(DeviceType.AUTO_INJECTOR, converters.toDeviceType("NOT_A_DEVICE"))
        assertEquals(ScheduleType.AS_NEEDED, converters.toScheduleType("NOT_A_SCHEDULE"))
        assertEquals(AdministrationKind.SC_INJECTION, converters.toAdministrationKind("NOT_A_KIND"))
        assertEquals(SymptomKind.SYMPTOM, converters.toSymptomKind("NOT_A_KIND"))
    }

    @Test
    fun `side effect converter handles quotes commas and unicode`() {
        val effects = listOf("nause,a", "headache \"severe\"", "douleur", "")
        val stored = converters.fromSideEffects(effects)
        assertTrue(stored.contains("nause,a"))
        assertEquals(effects, converters.toSideEffects(stored))
        assertEquals("[]", converters.fromSideEffects(emptyList()))
        assertEquals(emptyList<String>(), converters.toSideEffects("[]"))
    }

    @Test
    fun `raw export column maps cover every boolean and list field of the entities`() {
        // BackupCoordinator's raw snapshot writer needs to know which columns store
        // Booleans (INTEGER 0/1 -> JSON true/false) and List<String> converter columns
        // (JSON text -> real arrays). A future entity field missing from those maps would
        // export in the wrong JSON shape and make pre-migration snapshots unrestorable —
        // this test fails at design time instead. The runtime round-trip test in
        // BackupCoordinatorRobolectricTest is the second net.
        val entityTables = mapOf(
            MedicationEntity::class.java to "medications",
            InjectionLogEntity::class.java to "injection_logs",
            SymptomEntryEntity::class.java to "symptom_entries",
            WeightLogEntity::class.java to "weight_logs",
            DrugEntity::class.java to "drugs",
        )
        entityTables.forEach { (entityClass, table) ->
            val fields = entityClass.declaredFields
            val booleans = fields
                .filter { it.type == java.lang.Boolean.TYPE || it.type == java.lang.Boolean::class.java }
                .map { it.name }
                .toSet()
            val lists = fields
                .filter { List::class.java.isAssignableFrom(it.type) }
                .map { it.name }
                .toSet()
            assertEquals(
                "Boolean fields of $table missing from BackupCoordinator.BOOLEAN_COLUMNS",
                booleans, BackupCoordinator.BOOLEAN_COLUMNS[table].orEmpty(),
            )
            assertEquals(
                "List<String> fields of $table missing from BackupCoordinator.JSON_ARRAY_COLUMNS",
                lists, BackupCoordinator.JSON_ARRAY_COLUMNS[table].orEmpty(),
            )
        }
    }

    @Test
    fun `migration exception keeps its message cause class and stack trace`() {
        val cause = IllegalStateException("sqlite failure")
        val exception = DatabaseMigrationException("migration 1 to 2 failed", cause)

        assertEquals("migration 1 to 2 failed", exception.message)
        assertSame(cause, exception.cause)
        assertTrue(exception.stackTrace.isNotEmpty())
        assertEquals("migration 1 to 2 failed", DatabaseMigrationException("migration 1 to 2 failed").message)
    }

    @Test
    fun `backup conflict strategies are exactly the three documented values`() {
        assertEquals(listOf("OVERWRITE", "MERGE", "SKIP"), BackupCoordinator.ConflictStrategy.entries.map { it.name })
        BackupCoordinator.ConflictStrategy.entries.forEach {
            assertEquals(it, BackupCoordinator.ConflictStrategy.valueOf(it.name))
        }
        assertEquals(7, BackupCoordinator.SCHEMA_VERSION)
        assertEquals("bioshot_database", BackupCoordinator.DB_NAME)
    }
}
