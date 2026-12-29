# Shotsy-Inspired BioShot Redesign — Implementation Plan

Status: PROPOSED · Target: BioShot master (schema v5 → v6) · Repo: `fkurevija/BioShot`

## 1. Ground truth: what BioShot has today

Verified against the codebase (master, commit c922dd4):

| Area | Current state | Files |
|---|---|---|
| Schema | Room v5: `medications`, `injection_logs`, `symptom_entries`, `weight_logs`, `drugs` | `core/database/Entities.kt`, `BioLogDatabase.kt`, `DatabaseSchema.kt` |
| Scheduling | `ScheduleType` (W/D/MONTHLY/DAILY/AS_NEEDED/CUSTOM), `customIntervalDays`, loading-dose flag, `NextDoseResolver`, `ScheduleEngine` | `core/schedule/*` |
| Med levels | `PkCalculator` (half-life elimination, concentration curves) + `PkChartScreen` | `core/pk/*`, `feature/chart/PkChartScreen.kt` |
| Site rotation | `SiteRotation` (recent-window-4 policy), body map UI | `core/schedule/SiteRotation.kt`, `feature/log/components/InjectionLogBodyMap.kt` |
| Symptoms | Diary with severity/tags — **not linked to any injection** | `feature/symptom/*` |
| Weight | Logs with unit, body-fat %, waist — basic card only, no trend chart/goal | `feature/dashboard/components/BiologicHealthTrackerCard.kt` |
| Logging UX | Full form always visible (site, dose, lot, pain, notes, side effects) | `feature/log/components/InjectionLogInjectionForm.kt` |
| Presets | `BIOLOGIC_PRESETS` (Humira, Enbrel, Stelara, Cosentyx, Dupixent, Simponi) + `GLP1_PRESETS` | `feature/medication/MedicationSetupConstants.kt` |
| Exports | PDF + FHIR doctor reports | `feature/settings/*` |
| Backup | JSON snapshot, pre-migration safety backup, **import gate rejects any version ≠ current** | `core/database/BackupCoordinator.kt:108` |
| Reminders | WorkManager, opt-in, custom reminder list | `core/notifications/*` |
| UI shell | Navigation3 (`NavKey`), single `BioShotViewModel`, 7 screens | `feature/navigation/*` |
| Widgets | **None** (no AppWidget/Glance code anywhere) | — |
| Goals | **No goal weight, no adherence stats, no nutrition/hydration tracking** | — |

## 2. Shotsy feature matrix → Keep / Modify / Add

### KEEP (already at parity or better — protect these)
1. **Estimated medication-level chart** — BioShot's `PkCalculator` already implements Shotsy's signature feature. Extend, don't replace.
2. **Injection site rotation + body map** — `SiteRotation` policy is solid; surface it more (see Modify #3).
3. **Symptom diary** — keep the table; add dose linkage instead of restructuring.
4. **PDF + FHIR doctor export** — Shotsy only does PDF; FHIR is a BioShot differentiator.
5. **Backup/migration infrastructure** — pre-migration auto-backup + `DatabaseMigrationException` keep-data-on-failure is better than Shotsy's; extend it.
6. **WorkManager reminders** — keep; add widget countdown on top.
7. **Biologic + GLP-1 preset chips** — keep and enrich with per-drug PK data.

### MODIFY (redesign existing components)
1. **Dashboard → Shotsy-style "Today" home.** Currently three stacked cards. Restructure to: hero next-dose countdown (per active medication, Shotsy supports multiple concurrent meds — dashboard must show all, not just `NextDoseResolver.soonest`), medication-level sparkline (reuse `PkCurvePolicy.curve`), weight-trend mini chart, adherence streak. Card order persisted in DataStore (Shotsy's customizable dashboard).
2. **Injection logging → one-tap.** Shotsy logs in seconds. Pre-fill the form: timestamp=now, site=`SiteRotation.recommendedSite(...)`, dosage=last dose for that medication; collapse lot/pain/notes/side-effects behind an "Add details" expander. Add a persistent quick-log FAB.
3. **Symptoms tied to dose timeline.** Shotsy's key insight: side effects make sense relative to doses. Add `injectionLogId` FK; symptom form gets an optional "linked dose" picker; diary gains a timeline grouped by dose.
4. **Wizard → dose/titration plan.** BioShot has only an `isInitialLoadingDose` boolean. Shotsy has full dose planning. Add a `titration_steps` table + step editor in `MedicationSetupWizardScreen` (ordered dose ladder with optional start dates).
5. **Weight card → progress analytics.** Shotsy breaks weight trend down by dose step and injection site. New `WeightProgressScreen`: trend chart, goal line, % to goal, per-dose-step and per-site breakdowns.
6. **Backup import gate.** `BackupCoordinator.kt:108` uses `require(version == SCHEMA_VERSION)` — after the v6 bump this rejects every existing user backup. Change to `require(version <= SCHEMA_VERSION)` (reject newer only); kotlinx.serialization fills absent fields from entity defaults. **This is a hard prerequisite of the v6 migration, not optional.**
7. **PK chart → per-drug half-lives.** `drugs` table gets `halfLifeDays`; presets carry clinically-sourced half-lives (Humira ≈ 336 h, Enbrel ≈ 96 h, etc.) so `PkCalculator` uses drug-specific values instead of one default.

### ADD (new capability)
1. **Home-screen countdown widget (Glance)** — Shotsy's most visible feature. Next-dose countdown + med name + quick-log action. Requires Glance dependency, `AppWidgetProvider`-backed worker, widget-info XML, **and** a manifest `<receiver>` with `APPWIDGET_UPDATE` filter (missing receiver = widget never appears in picker).
2. **Goal weight + progress** — store in DataStore (`goalWeightKg`, `unit`) alongside existing settings keys; already covered by backup via `SettingsSnapshotStore`. No schema change. Drives the weight chart goal line and % to goal.
3. **Daily metrics (nutrition/hydration)** — new `daily_metrics` table (calories, protein, water) with quick-log chips on the dashboard. Shotsy tracks these; Apple-Health parity on Android = Health Connect (optional phase 3).
4. **Adherence stats** — on-time %, average lateness, current streak, computed from `injection_logs` vs schedule; shown on dashboard and in doctor export.
5. **Journey recap share card** — shareable text/image summary (doses taken, weight change, top side effects). Reuse PDF exporter plumbing for a compact variant.
6. **Health Connect sync** (optional, phase 3) — import weight entries; permission-gated, fail-open.

## 3. Database schema changes (v5 → v6)

### 3.1 DDL

```sql
-- 1. symptom_entries: link symptoms to doses (table REBUILD — SQLite cannot add FK via ALTER)
CREATE TABLE symptom_entries_v6 (
  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  timestamp INTEGER NOT NULL,
  severity INTEGER NOT NULL,
  symptomName TEXT NOT NULL,
  notes TEXT,
  tags TEXT NOT NULL DEFAULT '[]',
  injectionLogId INTEGER,
  FOREIGN KEY (injectionLogId) REFERENCES injection_logs(id) ON DELETE SET NULL
);
INSERT INTO symptom_entries_v6 SELECT id, timestamp, severity, symptomName, notes, tags, NULL FROM symptom_entries;
DROP TABLE symptom_entries;
ALTER TABLE symptom_entries_v6 RENAME TO symptom_entries;
CREATE INDEX IF NOT EXISTS idx_symptom_injectionLogId ON symptom_entries(injectionLogId);

-- 2. drugs: per-drug PK data (simple additive ALTER)
ALTER TABLE drugs ADD COLUMN halfLifeDays REAL;

-- 3. titration_steps: dose plans (new table, no rebuild)
CREATE TABLE IF NOT EXISTS titration_steps (
  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  medicationId INTEGER NOT NULL,
  stepOrder INTEGER NOT NULL,
  doseAmount TEXT NOT NULL,
  startDate INTEGER,
  notes TEXT,
  FOREIGN KEY (medicationId) REFERENCES medications(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_titration_medicationId ON titration_steps(medicationId);

-- 4. daily_metrics: nutrition/hydration (new table, one row per day)
CREATE TABLE IF NOT EXISTS daily_metrics (
  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  dayKey TEXT NOT NULL,            -- ISO yyyy-MM-dd, UNIQUE
  calories INTEGER,
  proteinG REAL,
  waterOz REAL,
  notes TEXT
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_daily_metrics_dayKey ON daily_metrics(dayKey);
```

### 3.2 Entity/DAO changes
- `SymptomEntryEntity` += `injectionLogId: Long? = null`; `SymptomDao` += `getSymptomsForInjection(logId)`, timeline query ordered by timestamp.
- New `TitrationStepEntity` + `TitrationStepDao` (CRUD + `getStepsForMedication` ordered by `stepOrder`); cascade delete handled by FK.
- New `DailyMetricEntity` + `DailyMetricDao` (upsert by `dayKey`).
- `DrugEntity` += `halfLifeDays: Double? = null`.
- `MedicationEntity`: **no change** (titration lives in its own table; avoids another medications rebuild).
- `Converters`: none needed (all scalars/JSON lists already handled).

### 3.3 Deliberately NOT in the schema
- Goal weight, units, dashboard card order → **DataStore** (`SettingsRepository`). Zero migration risk, already backed up by `SettingsSnapshotStore`.
- Adherence stats → computed at read time from `injection_logs`; no stored state to migrate.

## 4. UI component updates

| Component | Change |
|---|---|
| `DashboardScreen.kt` | Rebuild as Today-home: per-med countdown cards (all active meds), level sparkline (`PkCurvePolicy.curve`), weight mini-chart, adherence chip, quick-log FAB. Card order from DataStore. |
| `InjectionLogInjectionForm.kt` | One-tap mode: pre-filled defaults + collapsible details section. Keep existing fields/labels (no data loss). |
| `InjectionLogItemCard.kt` | Show linked symptom count badge; tap → symptom timeline for that dose. |
| `SymptomForm.kt` / `SymptomDiaryScreen.kt` | Optional linked-dose picker; timeline grouping by dose. |
| `MedicationSetupWizardScreen.kt` | Titration step editor (add/reorder/remove steps); drug picker from `drugs` table showing half-life. |
| `BiologicHealthTrackerCard.kt` | Upgrade to trend sparkline + goal line; tap → new `WeightProgressScreen`. |
| `PkChartScreen.kt` | Use `drug.halfLifeDays` when linked; label curve "estimated". |
| `SettingsScreen.kt` | Goal weight + unit, dashboard customization, Health Connect toggle (phase 3). |
| **New** `WeightProgressScreen.kt` | Trend chart, goal line, per-dose-step / per-site breakdown (Shotsy Results parity). |
| **New** `widget/NextDoseWidget.kt` | Glance widget: countdown, med name, quick-log deep-link. Manifest receiver + widget-info XML required. |
| **New** `DailyMetricsBar.kt` | Dashboard quick-log chips for water/protein/calories. |
| `BioLogNavGraph.kt` / `Screen.kt` | New routes `WeightProgress`, `DailyMetrics`; every named arg must exist in the target composable signature (known compile-error trap). |
| `BioShotViewModel.kt` | New StateFlows: `titrationSteps`, `dailyMetrics`, `goalWeight`, `adherenceStats`. Members at class-body level; declare StateFlows **above** any `init`/property that reads them (declaration-order NPE trap). |

## 5. Migration strategy

### Phase 1 — Schema & data layer (ship first, UI-independent)
1. `DatabaseSchema.VERSION = 6`; add `migration5To6` to `addMigrations(...)` in `BioLogDatabase.kt`; export `app/schemas/.../6.json`.
2. Implement DDL from §3.1 (rebuild pattern already proven by `migration4To5` and `convertLegacyColumn`).
3. **Fix backup gate first**: `require(version <= SCHEMA_VERSION)` — otherwise every v5 backup is rejected post-upgrade.
4. Entities/DAOs/repositories + unit tests.
5. **Migration seed test**: seed a v5 DB byte-exact from `migration4To5`'s output SQL (column names/types/notNull/FKs/indices must match `5.json` / generated `onValidateSchema`), insert the real identity hash from `app/schemas/.../5.json` into `room_master_table (id=42)`, set `PRAGMA user_version = 5`. Room validates *after* `onMigrate`, so a mismatched seed fails with "Migration didn't properly handle". Verify via `app/build/test-results/testDebugUnitTest/*.xml` (a `--tests` filter matching nothing still reports SUCCESS — check the XML).
6. Pre-migration safety backup already fires automatically in `buildDatabase` — no change needed.
7. **Sequence rule**: schema+migration must land and be installed (`adb install -r`, never clear data) before any UI that writes new columns — devices ahead of the code crash on open ("migration from N to M required but not found").

### Phase 2 — UI redesign
8. Dashboard rebuild + one-tap logging + symptom-dose linkage + titration editor + weight progress screen.
9. ViewModel wiring per established pattern (StateFlows in class body, `collectAsStateWithLifecycle().value` in nav graph, exact named-arg matching).
10. On-device launch verification after ViewModel wiring (unit tests with `UnconfinedTestDispatcher` can hide the declaration-order crash).

### Phase 3 — Shotsy parity extras
11. Glance countdown widget (manifest receiver + info XML + worker).
12. Daily metrics UI; journey recap share card; adherence stats in doctor export.
13. Health Connect weight import (permission-gated).

### Verification per phase (repo standard)
```
./gradlew testDebugUnitTest assembleDebug assembleRelease
./gradlew jacocoTestReport verifyCoverage        # coverage floor 15%
./gradlew assembleDebugAndroidTest
```
- Check `git status` for untracked junk before building (orphaned widget sources / stray `N.json` schemas break `SchemaVersionTest`); move aside, never delete.
- Stage files explicitly (no `git add -A`); one PR per phase, stacked PRs merged base-first.

## 6. Risks & mitigations
| Risk | Mitigation |
|---|---|
| Room post-migration validation failure | Byte-exact v5 seed test (§5.5); compare against generated `_Impl.kt` `onValidateSchema` |
| Backups rejected after v6 | Gate fix is phase-1 item #3, tested with a v5 backup fixture |
| Widget invisible in picker | Manifest `<receiver>` + `APPWIDGET_UPDATE` filter + provider meta-data; test with widget picker |
| ViewModel declaration-order NPE on device | StateFlows declared above `init`; on-device smoke test after phase 2 |
| Nav-graph arg mismatches | Named args must match composable signatures exactly; compile check per screen |
| Data loss on failed migration | Existing `DatabaseMigrationException` + pre-migration backup path unchanged; never `fallbackToDestructiveMigration` |

## 7. Effort estimate
- Phase 1 (schema/migration/tests/gate fix): ~2–3 days
- Phase 2 (UI redesign, 6 screens touched + 1 new): ~4–5 days
- Phase 3 (widget, metrics, recap, Health Connect): ~3–4 days
Total ≈ 2 weeks of focused work; Phases 1+2 are the user-visible redesign, Phase 3 is parity polish.
