Plan: Phase 10 drug wiring (branch fix/bioshot-phase10-drug-wiring from master)

Goal: add Drug <-> Medication relationship without replacing MedicationEntity.

Steps:
1. core.model.Medication: add `val drugId: Long? = null` (last param, defaulted) so drugId can cross the entity/domain boundary.
2. Entities.kt: add `drugId: Long? = null` to MedicationEntity with @ForeignKey(drugs.id, onDelete SET_NULL) + index; add DrugEntity (id, name, genericName, manufacturer, ndcCode, createdAt).
3. Daos.kt: add DrugDao (getAll/getAllList/getById/insert/update/delete/deleteAll).
4. BioLogDatabase.kt: add DrugEntity to entities, expose drugDao(), add migration4To5 (ALTER TABLE medications ADD COLUMN drugId INTEGER; create drugs table; index), add to addMigrations.
5. DatabaseSchema.kt: VERSION 4 -> 5 (BackupCoordinator.SCHEMA_VERSION follows via delegation).
6. New EntityMappers.kt: MedicationEntity<->Medication, DrugEntity<->Drug mappers.
7. Tests: EntityMappersTest.kt (round-trips incl. drugId null and set); add migration4To5 test to MigrationAndBackupRobolectricTest (seed v4, migrate, assert drugId column + drugs table + FK writable).
8. Run ./gradlew testDebugUnitTest (Room KSP exports schema 5.json; SchemaVersionTest validates max schema version == 5).
9. Commit in 3 logical commits (domain/mappers, database, tests), push, open PR (no merge).

Verification: testDebugUnitTest green, including SchemaVersionTest, CoreModelsTest, EntitiesPureTest, ConvertersTest, migration tests.