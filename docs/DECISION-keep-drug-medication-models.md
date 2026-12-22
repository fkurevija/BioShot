# Decision: Retain `core.model.Drug` and `core.model.Medication`

**Status:** DECIDED — KEEP (do not delete)

**Date:** 2026-12-22

**Scope:** `app/src/main/java/com/combustiblelemonlabs/bioshot/core/model/Drug.kt` and `Medication` (in `EnumsAndModels.kt`)

## Decision

Keep both `Drug` and `Medication`. Do not delete them.

## Rationale

They are the domain-model foundation for the planned Phase 10 feature ("Multi-Medication Stack Manager & Drug Interaction Advisory", `roadmap.md:55`, marked `[FUTURE]`). Deleting them now would remove the model layer the roadmap depends on and break dedicated test coverage, with no production coupling to untangle.

## Verification

### (1) Zero production references except `CoreModelsTest` — CONFIRMED
- `core/model/` contains exactly two files: `Drug.kt` and `EnumsAndModels.kt`.
- No production source file imports `com.combustiblelemonlabs.bioshot.core.model.Drug` or `.core.model.Medication`.
- Production references to the word "Medication" elsewhere (e.g. `MedicationListScreen`, `PkChartScreen`, `DashboardScreen`) resolve to the Room entity `core.database.MedicationEntity`, UI strings, or Material `Icons.Rounded.Medication` — **not** the `core.model.Medication` data class. `DashboardScreen` imports `DeviceType`, `InjectionSite`, `ScheduleType` from `core.model` but not `Medication` or `Drug`.
- `PkCalculator.kt` mentions "Drug" only in KDoc parameter descriptions, not as a type reference.
- The only code reference to both types is `app/src/test/java/com/combustiblelemonlabs/bioshot/core/model/CoreModelsTest.kt` (191 lines), which constructs and asserts `Drug` (lines 164-190) and `Medication` (lines 43-93).

### (2) `CoreModelsTest` passes — CONFIRMED
- `./gradlew testDebugUnitTest --tests "com.combustiblelemonlabs.bioshot.core.model.CoreModelsTest"` → `BUILD SUCCESSFUL` (15s, `:app:testDebugUnitTest` executed).

### (3) Documentation references them as planned features — CONFIRMED
- `roadmap.md:55`: "Phase 10: Multi-Medication Stack Manager & Drug Interaction Advisory [FUTURE]" — concurrent regimens, overlap/timing guidance.
- `AGENTS.md:123`: `medication/ # Medication setup wizard & biologic/GLP-1 presets` — documents the `feature/medication/` directory.
- `README.md:41`: "Medication library, injection site rotation map, and symptom diary." — lists medication as a key feature.

## Consequences of keeping

- No production code changes required; nothing imports these classes yet.
- `CoreModelsTest` remains green and continues to guard the model shape.
- The classes are `@Serializable` data models, ready to be wired into Phase 10 (multi-medication stack, drug-interaction advisory) without re-deriving the domain model.

## Rejected alternative

Delete `Drug`/`Medication`: rejected. Would break `CoreModelsTest`, discard the Phase 10 domain model, and contradict roadmap/AGENTS.md/README.md documentation. There are no production dangling references to clean up, so deletion yields no maintainability benefit.
