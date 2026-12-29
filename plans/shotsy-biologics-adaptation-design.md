# Adaptation Design: Shotsy-Style Clinical Tracking for Biologics

**Date:** 2026-12-14 · **Status:** Design proposal (no code changed)
**Inputs:** `plans/shotsy-feature-research.md` (Shotsy feature/UX inventory), BioShot source at
`app/src/main/java/com/combustiblelemonlabs/bioshot/`, `roadmap.md`.
**Constraints (user-directed):** local-only, single-user Android app. No accounts, auth, cloud
sync, telemetry, or payment tiers.

---

## 1. Thesis

Shotsy's proven patterns are *interaction* patterns, not *clinical* patterns. Almost every one
transfers to biologics — but the underlying clinical model differs enough that four things must
change: **route of administration**, **schedule variability**, **outcome measurement**, and
**PK parameter fidelity**. The design below keeps Shotsy's friction-free logging loop and
timeline-anchored insight model, and swaps the GLP-1-specific clinical assumptions for
biologics-accurate ones.

| Dimension | Shotsy / GLP-1 world | BioShot / biologics world |
|---|---|---|
| Schedule | Nearly always fixed weekly (daily for Saxenda) | q1w / q2w / q4w / q8w / q12w, induction phases, interval *changes* over time, PRN |
| Route | SC injection (or oral pill) | SC injection **and** IV infusion (infliximab, rituximab, ocrelizumab, vedolizumab IV…) |
| Primary outcome | Weight (continuous, scalar, user-measured) | Disease activity (episodic, often clinician-scored: DAS28, partial Mayo, PASI, EASI), flares, remission |
| PK stakes | Level chart is a nice-to-have (Shotsy+ feature) | Trough levels are *clinically meaningful* (loss of response, therapeutic drug monitoring, immunogenicity) — the level chart is core |
| Missed-dose stakes | Discomfort, appetite rebound | Flare risk, anti-drug-antibody (immunogenicity) risk — higher, but the app must respond with *information*, never dosing advice |
| Inventory | Pens, few doses per fill | Pens **and** vials, cold chain, lot tracking, biosimilar switches, dose splitting |

---

## 2. Pattern-by-Pattern Adaptation

Each row: Shotsy pattern → BioShot adaptation → clinical-accuracy guardrail. "Engine hook"
points at existing code that already supports (or must support) the pattern.

### P1 — One-tap logging with prefilled next dose
- **Shotsy:** log a shot in seconds; form prefills med/dose/date/time; explicit save.
- **Adaptation:** one-tap **administration** logging, route-aware. SC route keeps the body-map
  form (`InjectionLogScreen` + `InjectionLogInjectionForm`). IV route gets an infusion form:
  facility, start/end time, premedications taken, reaction severity (0–4), notes. Prefill from
  `NextDoseResolver.soonest()`.
- **Guardrail:** never auto-mark a scheduled dose as taken (Shotsy deliberately changed this in
  v2.0.0 — anti-fabrication). Log **actual** administration time, never the scheduled time.
- **Engine hook:** `NextDoseResolver`, `InjectionLogRepository`.

### P2 — Countdown hero card + widgets
- **Shotsy:** next-shot countdown is the dashboard anchor; home-screen widgets.
- **Adaptation:** keep `NextDoseCountdownCard`, add an **interval-progress bar** ("Day 9 of 14")
  — biologics users think in intervals, and trough awareness matters more as intervals lengthen.
  Widgets (roadmap Phase 4, Glance): countdown + interval progress + quick-log.
- **Guardrail:** overdue state says "Dose is due or overdue" (already exists) **plus** "Log it
  when you take it — contact your care team if this is a pattern." No catch-up dosing suggestions.
  When a late dose is logged, the schedule re-anchors to the *actual* last dose (current
  `ScheduleEngine.calculateNextInjection(lastInjectionDate…)` behavior — correct; surface it in
  the UI so the re-anchor is visible, not silent).
- **Engine hook:** `DoseSchedule.countdownParts`, `ScheduleEngine`.

### P3 — Estimated medication-levels chart (signature feature)
- **Shotsy:** area chart of estimated concentration; symptoms overlaid; gated behind Shotsy+.
- **Adaptation:** BioShot already has this (`PkChartScreen`, `PkCalculator`) — and for biologics
  it is *more* important, not less. Three required upgrades:
  1. **Per-drug PK parameters.** `PkCurvePolicy` currently hardcodes one half-life (336 h) and
     bioavailability (0.85) for *every* drug. That is wrong across the preset list: Enbrel
     (etanercept) t½ ≈ 3–4 days vs Stelara (ustekinumab) t½ ≈ 3–4 weeks vs Humira ≈ 2 weeks.
     Move half-life + bioavailability onto the drug/preset record with provenance (label or
     published PK literature), user-overridable, with the current constants as explicit fallback.
  2. **Route-aware modeling.** IV infusion: bioavailability 1.0 and **no absorption phase**
     ( Bateman absorption term collapses — model as instantaneous input or a very short
     absorption half-life). SC: keep first-order absorption, F ≈ 0.5–0.8 per drug.
  3. **Trough-window shading** (roadmap Phase 7): shade the predicted end-of-interval trough
     (Cmin) region so users see "where in the cycle am I" — this is the biologics analog of
     Shotsy's level chart and the basis for flare/PK correlation.
- **Guardrail:** every rendered curve carries `PkCalculator.DISCLAIMER_TEXT` ("ESTIMATE ONLY…")
  in the UI, not just in code. Parameters shown with their source. All time math in epoch
  millis (already the case) — Shotsy shipped a "levels chart spike when clocks change" bug;
  chart x-buckets must be instants, never local-midnight day boundaries.
- **Engine hook:** `PkCalculator`, `PkCurvePolicy` (needs refactor), `PkChartScreen`.

### P4 — Injection site rotation
- **Shotsy:** visual body map, "next site up" memory, per-site outcome analytics.
- **Adaptation:** keep for SC route (`InjectionLogBodyMap`, `SiteRotation` recommended-site
  logic already matches Shotsy's behavior). Extend analytics: **side-effect and pain outcomes
  per site** (Shotsy's "which site is having the best results"). For IV route, site becomes an
  optional access-site/facility field, not the 8-region map.
- **Guardrail:** fix the copy/logic mismatch found in code — the warning banner in
  `InjectionLogInjectionForm` says "within your last 3 injections" but
  `SiteRotation.RECENT_WINDOW = 4`. One constant, one message. Rotation guidance is
  lipohypertrophy prevention (informational), not a medical directive.
- **Engine hook:** `SiteRotation`, `InjectionLogBodyMap`.

### P5 — Side effects / symptoms on the dose timeline
- **Shotsy:** symptoms sit on the same timeline as doses; severity slider; custom symptoms;
  calendar view; overlay on the level chart.
- **Adaptation:** `SymptomDiaryScreen` already merges injections + symptoms on one timeline
  (`TimelineCard`/`TimelineItem`) — the right foundation. Two additions for biologics:
  1. **Condition tagging.** Entries and medications carry a condition tag (RA, IBD, PsO, AD,
     AS, …) so flare diaries are disease-scoped when a user runs multiple therapies.
  2. **Disease-activity entries distinct from side effects.** A flare of underlying disease and
     an infusion reaction are different clinical events. Reuse `SymptomEntryEntity` with a
     `kind` discriminator (`SYMPTOM` vs `DISEASE_ACTIVITY` vs `ADMINISTRATION_REACTION`) plus an
     optional `instrument` field, rather than a new table.
- **Guardrail:** disease-activity options must be **named, recognizable instruments or plainly
  labeled patient-reported proxies** (e.g., "Patient global health (0–10)", "Stool frequency
  vs. normal", "Joint pain count (simplified, self-reported)"). Never display a computed score
  the user did not enter under a validated-instrument name (no self-computed "DAS28"). Clinician
  scores (DAS28, partial Mayo, PASI) are entered as-is with a source note.
- **Engine hook:** `SymptomRepository`, `SymptomDiaryScreen`, `TimelineCard`.

### P6 — Per-dose-step chart segmentation
- **Shotsy:** weight trend segmented by dose step (0.5 mg vs 1 mg response).
- **Adaptation:** biologics titrate by **interval and phase**, not just dose: induction →
  maintenance → interval shortening (loss of response) → interval lengthening (remission/
  step-down). Segment trend charts (symptom severity, flare rate, weight for GLP-1 mode) by
  **regimen phase**, derived from actual log history: each distinct (dosage, interval) epoch
  between schedule changes. `LoadingDosePolicy`/`InductionNotes` already model induction;
  generalize to a phase-epoch derivation over logs.
- **Guardrail:** derived phases are labeled "derived from your logged doses" — the app does not
  claim to know the prescribed regimen beyond what the user logged.
- **Engine hook:** `LoadingDosePolicy`, `ScheduleEngine.generateUpcomingSchedules`, log history.

### P7 — Maintenance mode → stable-disease mode
- **Shotsy:** after goal weight, reframe from loss to maintenance.
- **Adaptation:** after a user-entered clinician-confirmed remission/stable period, reframe the
  dashboard: **flare-free interval counter**, "days since last flare", adherence streak, instead
  of weight-centric cards. Weight tracker stays for GLP-1 mode; for biologics mode it is
  demoted to a secondary metric (some biologics — e.g., for PBC/IBD — have nothing to do with
  weight).
- **Guardrail:** remission/stable status is **user- or clinician-entered**, never computed by
  the app from symptom gaps (absence of logged flares ≠ remission).
- **Engine hook:** `BiologicHealthTrackerCard` (currently weight-only), `DashboardScreen`.

### P8 — Doctor PDF / clinical export
- **Shotsy:** appointment-oriented PDF: doses, sites, trends, side effects.
- **Adaptation:** BioShot already exports PDF + FHIR (`PdfReportExporter`, `FhirReportExporter`).
  Extend both with: route of administration, infusion details (start/end, premedication,
  reactions), condition tags, disease-activity entries, regimen-phase segmentation, and an
  **adherence summary** (on-time vs late vs missed counts per interval — prescribers care about
  interval drift for loss-of-response decisions). FHIR: `MedicationAdministration` gains
  `route` coding; disease-activity entries map to `Observation`.
- **Guardrail:** exports show actual timestamps, lot numbers, and the ESTIMATE ONLY disclaimer
  on any PK section. Export state must not leak between exports (Shotsy PDF bug class).
- **Engine hook:** `PdfReportExporter`, `FhirReportExporter`, `DoctorExportScreen`.

### P9 — Late-dose handling
- **Shotsy:** late-dose policies so the schedule doesn't silently break.
- **Adaptation:** overdue banner + explicit "log when actually taken" flow; next dose
  re-anchors to actual last dose; **flag intervals that ran longer than prescribed** on the
  timeline and in export (interval drift is clinically relevant for biologics — it's often how
  loss of response presents).
- **Guardrail:** the app never suggests a catch-up dose, doubling, or schedule change. Language:
  "This dose was 6 days late. Log the actual time you took it. Talk to your care team about
  missed-dose plans." (Biologics-specific missed-dose instructions live in the drug label /
  prescriber, not the app.)
- **Engine hook:** `NextDoseResolver`, `DashboardComponents.NextDoseCountdownCard`.

### P10 — Multiple simultaneous medications
- **Shotsy:** multi-med with independent schedules; switching preserves history.
- **Adaptation:** already structurally supported (`NextDoseResolver.soonest`, per-med logs,
  `drugId` FK from Phase 10 drug wiring). Biologics stacks are real: biologic + methotrexate +
  biologics-adjacent supportive meds. Dashboard hero should show the soonest dose but keep a
  per-med list visible.
- **Guardrail:** no interaction/advisory logic yet (roadmap Phase 10, future) — and when it
  arrives it must be informational with disclaimers, never "safe to combine" language.
- **Engine hook:** `NextDoseResolver`, `MedicationRepository`.

### P11 — Custom doses, presets, switching
- **Shotsy:** custom/compounded doses; med catalog; switching keeps history.
- **Adaptation:** preset engine exists (`BIOLOGIC_PRESETS`, `GLP1_PRESETS`). Add: **biosimilar
  awareness** (same active ingredient, different product/lot — track via `DrugEntity` +
  `lotNumber` on logs), dose-splitting from vials (`SyringeCalculatorCard` exists), and
  per-preset default PK parameters (see P3).
- **Guardrail:** biosimilar substitution is logged as a distinct product with its own lot;
  the app does not label one biosimilar "equivalent" to a reference product.
- **Engine hook:** `MedicationSetupConstants`, `DrugEntity`, `SyringeCalculatorCard`.

---

## 3. Biologics-Only Surfaces (no Shotsy analog)

1. **Infusion visit tracking** — facility, start/end time, premedications, reaction grading.
   New nullable columns on `injection_logs` + an `AdministrationKind` discriminator
   (`SC_INJECTION` / `IV_INFUSION`), keeping the table name for migration simplicity. Body map
   hidden for IV; reaction-severity slider (0–4) replaces pain-as-primary field (pain stays).
2. **Disease-activity instruments** per condition tag (see P5) — named proxies + clinician-score
   entry, no self-computed validated scores.
3. **Trough / interval-progress awareness** (P2, P3) — "day N of interval", predicted trough
   shading, symptom-overlay at trough.
4. **Cold-chain inventory & refill alerts** (roadmap Phase 7) — vial vs pen counts, expiration,
   low-stock (< 2 doses) notification. `inventoryCount`/`expirationDate` columns already exist.
5. **Adherence-stakes framing** — informational copy only: missed biologics doses *can* matter
   (flare/immunogenicity risk); the app's response is reminders + drift flagging + care-team
   prompt, never alarm or dosing advice.

---

## 4. Data Model Delta (proposal: schema v5 → v6)

Minimal, additive, migration-friendly (follows the `DatabaseSchema.VERSION` /
`BackupCoordinator` / Room-migration patterns already in the repo; backup gate accepts
`version <= SCHEMA_VERSION` per existing hardening):

| Change | Where | Notes |
|---|---|---|
| `AdministrationKind` enum (`SC_INJECTION`, `IV_INFUSION`) | `core/model/EnumsAndModels.kt` + `injection_logs.kind` column, default `SC_INJECTION` | Existing rows backfill correctly |
| Nullable infusion fields: `infusionStartedAt`, `infusionEndedAt`, `premedication`, `reactionSeverity` (0–4), `facility` | `injection_logs` | Only populated for IV kind |
| `conditionTag` (string, nullable) | `medications`, `symptom_entries` | Disease scoping; free text + suggestion chips |
| `kind` discriminator + nullable `instrument` on symptom entries | `symptom_entries` | `SYMPTOM` / `DISEASE_ACTIVITY` / `ADMINISTRATION_REACTION`; default `SYMPTOM` |
| Per-drug PK params: `halfLifeHours`, `bioavailability` (nullable doubles) + `pkSourceNote` | `drugs` table (or preset catalog) | `PkCurvePolicy` becomes per-med lookup with current constants as fallback |
| `route` on `drugs`/presets | preset catalog + `drugs` | Drives form selection and PK modeling |

Deliberately **not** adding a `regimen_phases` table yet: phase epochs are derivable from
(dosage, interval) changes across logged doses + `InductionNotes`. Add the table only if
derivation proves ambiguous in practice (YAGNI; matches repo "simplicity first" rule).

---

## 5. Clinical-Accuracy Guardrails (hard rules for every screen)

1. **Estimates are labeled.** Any PK number rendered in UI or export carries the ESTIMATE ONLY
   disclaimer and its parameter source. No bare concentration numbers.
2. **No dosing advice, ever.** No catch-up doses, no interval-change suggestions, no
   "you should skip/take extra". Overdue → log actual time + care-team prompt.
3. **Never auto-complete scheduled doses.** Future doses are suggestions until the user logs
   them (Shotsy v2.0.0 lesson).
4. **No invented clinical scores.** Validated instruments appear by name only for
   clinician-entered values; self-report proxies are plainly labeled as such.
5. **Time correctness.** Epoch-millis math everywhere (current design); chart buckets on
   instants; unit-test DST/clock-change edges (Shotsy shipped a clock-change spike bug).
6. **Actuals, not schedules, in exports.** Timestamps, lots, routes, and reaction grades are
   what was logged — scheduled-vs-actual drift is surfaced, never smoothed.
7. **Local-only.** No accounts, sync, or telemetry (user constraint); JSON backup/restore +
   optional biometric lock (roadmap Phase 6) are the portability story.
8. **Derived data is labeled derived.** Regimen phases, adherence stats, flare-free intervals:
   show how they were computed ("derived from your logged doses").

---

## 6. Phasing (mapped to `roadmap.md`)

| Step | Content | Roadmap anchor |
|---|---|---|
| A | Per-drug PK params + route-aware `PkCurvePolicy` refactor; fix RECENT_WINDOW copy mismatch | Phase 7 prerequisite; correctness debt |
| B | `AdministrationKind` + infusion fields (schema v6) + route-aware log form | New (biologics core) |
| C | Condition tags + symptom `kind`/`instrument` (schema v6, same migration) | Phase 2 extension |
| D | Interval-progress bar + overdue care-team copy + re-anchor visibility | Phase 3 (dashboard hero) |
| E | Trough shading (Cmin/Cmax) + symptom overlay on PK chart | Phase 7 |
| F | Regimen-phase segmentation on trend charts | Phase 7/9 analytics |
| G | Stable-disease mode reframing | New |
| H | Export extensions (route, infusion, disease activity, adherence summary) + FHIR route coding | Phase 5 extension |
| I | Glance widgets: countdown, interval progress, quick log | Phase 4 |
| J | Low-stock refill alerts + cold-chain inventory polish | Phase 7 |

A and D are cheap and fix real accuracy/UX gaps today; B–C are the schema moment (one
migration); the rest ride existing roadmap phases.

---

## 7. Test Plan Highlights (Shotsy bug history as a checklist)

- **PK:** per-drug params select correctly; IV curve has no absorption tail; SC F < 1 respected;
  ka≈kel Bateman limit still covered (`PkCalculator` edge case exists — keep its tests).
- **Clock edges:** DST transition days, user-tz changes between logs, midnight-boundary logging
  — no chart spikes, no off-by-one-day countdowns (Shotsy release-note bug class).
- **Schedule:** late-dose re-anchor produces the expected next date; overdue clamp
  (`countdownParts` already clamps — test it); loading-dose index vs log-count drift after an
  edit/delete of a log (`LoadingDosePolicy.currentLoadingIndex` uses log count — deleting a log
  shifts the index; test and decide whether index should be stored, not derived).
- **Migration:** seed v5 → migrate v6 → assert backfilled defaults (`SC_INJECTION`, `SYMPTOM`);
  follow the existing `MigrationAndBackupRobolectricTest` seeding discipline (exact prior
  migration schema, identity hash, `user_version`).
- **Reminder reliability:** Shotsy's known "reminders that sometimes stopped" issue → regression
  test that `WorkManagerReminderScheduler` reschedules after med edit/import (the
  `RescheduleRemindersUseCase` seam exists — exercise it).
- **Export isolation:** two consecutive PDF exports don't share state; Cancel clears
  (Shotsy PDF notes).
- **Site rotation:** banner text and `RECENT_WINDOW` agree; recommended-site excludes the full
  recent window.

---

## 8. Anti-Patterns (do not copy from Shotsy)

- Paywalling the level chart — BioShot is free/local; the PK chart is a core clinical feature,
  not a premium tease (and for biologics it's the differentiator).
- Weight-centric dashboard as the default for biologics users — disease activity is primary;
  mode-switch, don't assume.
- Gamified streaks that punish a sick day — flare-free counters are informational, not
  achievement mechanics; a missed dose due to illness must not "break" anything shamefully.
- Auto-advance of schedules on time passing — doses are logged events, not calendar ticks.
- Community/social features — out of scope for a local-only clinical tracker.

---

## 9. Open Questions (need product decision before build)

1. Infusion reaction grading: use a plain 0–4 severity slider, or a named CTCAE-style checklist
   per reaction type? (Slider is simpler; checklist is more export-useful. Recommendation:
   slider now, checklist in export phase if prescriber feedback asks.)
2. Condition tags: fixed enum vs free text with suggestions? (Recommend free text + chips;
   enums age badly across specialties.)
3. Should `LoadingDosePolicy` index become stored state rather than derived from log count?
   (Derived is simpler but fragile under log edits — see §7.)
4. Health Connect read-only weight sync (Shotsy+ analog, device-level, no account): in scope
   for biologics mode at all, or GLP-1 mode only?
