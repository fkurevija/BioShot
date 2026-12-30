# Implementation Plan: Close BioShot's Functional Gap vs. Shotsy

Source: competitive comparison (BioShot vs. Shotsy), Dec 2026.

## Overview
BioShot is a clinical biologic + GLP-1 + IV therapy tracker; Shotsy is a mature,
consumer-facing GLP-1-first tracker. This plan closes BioShot's most important
functional gaps while *strengthening* its clinical identity rather than diluting it.
Work is ordered by impact × strategic-fit ÷ effort.

## Prioritization Principles
1. Correctness and clinical credibility first (drug-specific PK).
2. Leverage data BioShot already collects (site rotation, weight, dosing history).
3. Meet consumer expectations where they matter (Health Connect).
4. Scope-expansion features (nutrition, oral, recap) are explicit product decisions —
   not default drift.

## Task List

### Phase 1 — Clinical correctness & depth (on-identity, highest priority)
- [ ] **Task 1: Drug-specific PK parameters** (M) — replace the single generic ~14-day
  half-life with per-drug PK profiles (e.g. adalimumab ~14d, semaglutide ~7d,
  tirzepatide ~5d); wire into `PkCurvePolicy` + the estimated-levels widget.
  *Done when:* GLP-1 curves use ~7d half-life, biologics stay ~14d, disclaimer intact.
- [ ] **Task 2: Weight trends by injection site** (S–M) — add a weight-by-site
  view/chart from the existing body map + weight logs. *Done when:* weight can be
  charted grouped by injection site.

### Checkpoint: Phase 1
- [ ] PK reflects per-drug half-life; weight-by-site renders; tests pass; build clean.

### Phase 2 — Consumer expectations
- [ ] **Task 3: Health Connect sync — Android weight** (L) — read weight from Health
  Connect and surface it alongside manual logs in charts. *Done when:* weight syncs +
  charts. (Start weight-only; add nutrition later if Phase 3 says yes.)
- [ ] **Task 4: Oral medication support** (M, *pending scope decision*) — an "oral"
  medication type (daily/weekly pills, no injection site). *Done when:* oral meds are
  loggable + schedulable.

### Checkpoint: Phase 2
- [ ] Health Connect weight syncs; (if in scope) oral meds loggable.

### Phase 3 — Scope-expansion decisions (optional, audience-dependent)
- [ ] **Task 5: Nutrition tracking** (L, *only if going consumer*) — protein/water/calories.
- [ ] **Task 6: Maintenance mode / goal weight + Journey Recap** (M / S–M) — GLP-1
  lifecycle + shareability.

### Checkpoint: Phase 3
- [ ] Decided features shipped; others explicitly deferred.

### Phase 4 — Ongoing polish
- [ ] **Task 7: Chart/UX maturity pass** (ongoing) — interactivity, goal lines,
  Shotsy-level chart polish.

## Risks and Mitigations
| Risk | Impact | Mitigation |
|------|--------|------------|
| Scope creep dilutes the clinical identity | Med | Decide audience before Phase 3; keep wellness features optional |
| Health Connect permission/complexity | Med | Start with weight-only read sync |
| PK parameter accuracy | Med | Use published PK data + keep the clinical disclaimer |

## Open Questions
- Is BioShot staying clinical/biologic-first, or broadening to consumer GLP-1?
  (Determines whether nutrition / oral / recap are in scope.)
- Android-only (Health Connect), or also iOS (Apple Health)?