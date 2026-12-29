# Shotsy Data Model & Architecture Analysis — Input for Biologics Adaptation

Analyzed 2026-12-27. Shotsy is closed-source; no public source code exists. This analysis
reconstructs its data model from primary evidence and flags confidence per claim.

**Evidence sources**
- A real Shotsy CSV export (Turkish locale), published at `github.com/koyuncuem/ShotTracker` (`data.csv`) — **high confidence** on export schema.
- Three independent importers that document the same export: PepBloom (`pepbloom.app/switch/shotsy`), Kairo (`opportunelabs.app/switch-from-shotsy`), ShotTracker (imports + re-exports "the exact Shotsy format") — **high confidence**.
- Official: shotsyapp.com (features, injection-site articles), US App Store listing + version history, privacy policy (updated 2026-11-23) — **high confidence** on features/storage.
- Third-party benchmarks (pepti.app, offgriddose.com, bodybuddy.app, glowise.app) — **medium confidence**, corroborating.

---

## 1. Shotsy's reconstructed data model

### 1.1 The day is the organizing key (export layout)

The CSV export is **one row per calendar day**, not one row per event. Columns (verbatim header
from the real export, Turkish locale):

```
Date, Avg Tirzepatid Level (mg), Shot, Time, Site, Pain Level, Taken, Shot Notes,
Ağırlık (kg), Yiyecek Gürültüsü, Mide Yanması, Bulantı, Baskılanmış İştah, Day Notes
```

Which splits into three field groups:

| Group | Fields | Cardinality per day |
|---|---|---|
| **Dose event** | `Shot` (medication + amount in one cell, e.g. `"Mounjaro 2.5mg"`; no unit ⇒ mg), `Time` (24h), `Site`, `Pain Level` (float, e.g. `0.0`), `Taken` (Yes/No), `Shot Notes` | 0..n (0 on non-dose days; rows still emitted for empty days) |
| **Daily metrics** | `Weight (kg or lbs)` (unit in localized header), one **column per symptom** (localized names; severity numeric ~1–5 or mild/moderate/severe — scale unverified), calories/protein/water (in-app; not in this export sample) | 0..1 each |
| **Derived** | `Avg <Drug> Level (mg)` — daily average of the estimated concentration curve (ShotTracker mirrors it as "average of hourly estimates across the day") | computed, stored per day in export |
| **Free text** | `Day Notes` | 0..1 |

Implication: Shotsy's internal store is almost certainly **event-keyed** (dose logs, weight logs,
symptom logs keyed by date) and the *export* denormalizes into a day-keyed wide table. Multiple
importers confirm the internal/external split: they parse the day rows back into discrete
doses/weigh-ins/side-effects, and Kairo explicitly notes "one row per day … days with nothing to
import are set aside."

### 1.2 Inferred entities

```
MedicationCatalogEntry (curated, app-shipped)
  ├─ name/brand (Ozempic, Wegovy, Mounjaro, Zepbound, Rybelsus, Saxenda, Victoza,
  │   Trulicity, Foundayo, Wegovy Pill, + retatrutide mentions)
  ├─ form: weekly injection | daily oral pill (pills iOS-only)
  ├─ dose ladder / titration steps (e.g. Ozempic 0.25→0.5→1→2 mg, ≥4 wks per step)
  ├─ PK parameters: half-life (or full clinical PK) per "peer-reviewed clinical data"
  └─ level-estimation support flag (semaglutide/tirzepatide/liraglutide/dulaglutide)

UserMedication (user instance)
  ├─ catalog entry or custom (compounded, custom dose)
  ├─ schedule: day-of-week + time (weekly) OR daily; per-medication, multiple concurrent
  ├─ reminder settings (countdown, next-dose notifications, home-screen widgets)
  └─ site rotation config: which sites, in what order (v1.4.1: user picks sites + rotation order)

DoseEvent / ShotLog
  ├─ medicationId, dateTime, doseAmount (+unit)
  ├─ site (enum, see 1.3), painLevel, taken: bool, notes

DailyEntry (keyed by date)
  ├─ weight (+unit), calories, protein, water, dayNotes
  └─ avgEstimatedLevel (derived from PK model over dose history)

SymptomEntry
  ├─ date, symptomName (user-customizable — reviews confirm "add my own side effects"),
  │   severity (slider in-app)
  └─ optionally associated with dose/site/nutrition/hydration for pattern analysis
     (official FAQ: "associate these side effects with specific doses, injection sites,
     nutrition, or hydration")

InjectionSite (enum-like, official count: "12 distinct sites across abdomen, thighs, upper arms")
  └─ observed values: "Stomach - Upper Left/Upper Mid/Upper Right",
     "Stomach - Lower Left/Lower Mid/Lower Right", (thigh L/R, arm L/R per label guidance),
     "Unknown" (added v1.4.1). "Stomach - Left/Right Mid" added in a later version.
```

### 1.3 Injection sites & rotation

- 12 distinct sites across **abdomen, thigh, upper arm** (official how-to article); abdomen is
  subdivided upper/mid/lower × left/right. An `Unknown` option exists for forgotten sites.
- Rotation is **automatic and order-configurable**: "Injection sites now rotate automatically
  from one site to the next as you add new shots, and you can choose which injection sites and
  what order for the rotation" (v1.4.1 release notes). The app "remembers where you injected
  last and suggests the next site."
- Analytics tie site to outcomes: **Injection Site Stats** — "side effects per jab site"
  (v3.3.1). This requires a durable site label per dose event + join to symptom entries.

### 1.4 Scheduling & adherence

- Per-medication schedules with **separate schedules, countdowns, and reminders for multiple
  concurrent medications** ("advanced scheduling system", App Store version history).
- The `Taken` Yes/No column distinguishes **scheduled dose** from **actually taken** — i.e.
  Shotsy materializes scheduled dose instances and records adherence against them, rather than
  deriving the schedule purely from history.
- Dose planning/titration: plan future step-ups; the model has no explicit "phase" entity —
  titration is implicit in the dose amounts of successive logs plus a planning UI.
- Edge case handled in v3.4.2: "a shot taken earlier on a new schedule's first day not counting
  toward that day's dose" — schedule changes are versioned against history.

### 1.5 PK / estimated medication levels

- Charts "based on peer-reviewed clinical data" for semaglutide (incl. oral), tirzepatide,
  liraglutide, dulaglutide. Per-drug half-life constants; curve accumulated over the dose
  history; per-medication independent curves ( ShotTracker, which mirrors Shotsy's format, draws
  one curve per peptide so concurrent use doesn't sum).
- Premium feature (Shotsy+); explicitly "estimates, not measurements."
- Stored/exported as a **daily average level** alongside the dose rows.

### 1.6 Analytics that imply relational requirements

- **Dosage Stats**: total + average weekly weight change **per dose level** ⇒ dose amount must be
  queryable per day and joined to weight series; dose-level boundaries tracked over time.
- **Injection Site Stats**: side effects **per site** ⇒ site label per dose joined to symptoms.
- **Before-first-dose section** for weight history ⇒ weight series independent of dose start.
- Per-medication chart show/hide (v3.2.x) ⇒ all series tagged by medication.

### 1.7 Storage & sync architecture (official privacy policy)

| Platform | Health-entry storage | Account |
|---|---|---|
| iOS | On-device **SwiftData**, synced via user's **private CloudKit/iCloud database** (Apple ID-bound; company has no access) | None required |
| Android | **Google Firebase**, tied to Google Sign-In account + platform user ID | Required |

- Health Connect (Android) / Apple Health (iOS): **read-only import** of weight, hydration,
  nutrition (calories/protein); history window up to 6 months before first shot. Shotsy does not
  write back.
- Side services (never receive health entries, per policy): RevenueCat (subscriptions),
  Firebase Analytics/GA + Mixpanel + AppsFlyer (product analytics/attribution), Crashlytics,
  Zendesk (support), Supabase (anonymous US-iOS experience data only; free-text excluded).
- Export: CSV (day-keyed wide format above) + PDF clinician report (dose amounts, shot markers
  aligned to weight curve, nutrition chart, notes page). Backup/restore via iCloud or local
  backup; automatic backups expanded to measurements, notes, side effects.

---

## 2. BioShot's current model (Room, schema v5) — for comparison

```
drugs            (id, name, genericName, manufacturer, ndcCode)          ← catalog, FK target
medications      (id, name, dosage:String, frequency:ScheduleType,
                  customIntervalDays, deviceType, notes, createdAt,
                  isInitialLoadingDose, loadingDoseAmount:String,
                  inventoryCount, expirationDate, drugId FK→drugs)
injection_logs   (id, medicationId FK, timestamp, site:InjectionSite[8],
                  dosageGiven:String, lotNumber, notes, painLevel:Int?,
                  sideEffects:List<String>)
symptom_entries  (id, timestamp, severity, symptomName, notes, tags)     ← ORPHANED (no FK)
weight_logs      (id, timestamp, weight, unit, bodyFatPercentage,
                  waistCm, notes)                                        ← ORPHANED (no FK)
```

Engines: `ScheduleEngine` (interval math + loading-dose interval list + index),
`LoadingDosePolicy` (parses "Weeks 0, 2, 4" free text from `notes`/`loadingDoseAmount`),
`PkCalculator` (1-compartment first-order absorption/elimination, parameterized but presets carry
no PK constants), `SiteRotation` (recent-window-4, "first site not in window"), presets in
`MedicationSetupConstants` (name/dosage/scheduleType/days only).

### Parity with Shotsy

| Capability | Shotsy | BioShot |
|---|---|---|
| Dose log w/ time, site, pain, notes | ✅ | ✅ (`InjectionLogEntity`) |
| Multiple concurrent meds, separate schedules | ✅ | ✅ (medicationId FK) — hero dashboard is single-med oriented |
| Taken/skipped adherence flag | ✅ (`Taken` col) | ❌ (schedule derived from last log) |
| Site rotation w/ suggestion | ✅ ordered, configurable | ⚠️ coarse (8 sites, no sub-zones, no UNKNOWN, no user order) |
| Side effects, customizable | ✅ per-day, custom names, severity | ⚠️ table exists, severity+tags, but **not linked** to med/log/day |
| Weight + body metrics | ✅ weight/calories/protein/water | ✅ weight/bodyFat/waist (no nutrition), **not linked** |
| PK level estimation | ✅ per-drug clinical params, premium | ✅ engine exists, **no per-drug params in catalog/presets** |
| Titration/loading phases | ⚠️ implicit (dose ladder + planning UI), **no induction/loading concept** | ✅ explicit `isInitialLoadingDose` + interval list (string-parsed) |
| Inventory/lot/expiry | ❌ (per benchmarks) | ✅ `inventoryCount`, `expirationDate`, `lotNumber` |
| Per-dose-level & per-site analytics | ✅ | ❌ (needs joins first) |
| Exports | CSV + PDF | JSON backup + PDF + **FHIR** (stronger clinically) |
| Health-platform import | ✅ Apple Health/Health Connect (read-only) | ❌ |

---

## 3. Adaptation recommendations for biologics

What Shotsy's model gets right for this domain, and what BioShot must change:

1. **Link the orphaned tables — this is the #1 gap.** Shotsy's differentiating analytics
   (side effects per site, weight change per dose, symptom↔dose pattern spotting) all fall out of
   joins that BioShot's schema currently cannot express. Add to `symptom_entries`: optional
   `medicationId`, `injectionLogId` (or at minimum date-key correlation), and to `weight_logs`:
   optional `medicationId`. Biologics specifically need **days-since-dose** correlation (flare
   vs. trough, `Cmin` before next dose) — roadmap phases 2/7/9 already assume this join exists.

2. **Model scheduled dose instances, don't derive schedule from history.** Shotsy's `Taken`
   flag + per-med schedule objects beat BioShot's "next dose = last log + interval" approach for
   q4w/q8w/q12w regimens where a postponed dose shifts everything downstream and adherence
   matters (cost, efficacy). Add a `dose_schedule_instances` table (medicationId, plannedAt,
   status: taken/skipped/postponed/missed, actualLogId?) or at least a `skipped` marker on logs.
   Keep `ScheduleEngine` as the planner that materializes instances.

3. **Replace string-parsed loading doses with structured phases.** `LoadingDosePolicy` regex-
   parsing "Weeks 0, 2, 4" out of `notes` is fragile and Shotsy offers no better pattern (it has
   no loading concept at all — this is a genuine BioShot advantage to harden, not copy). Add a
   `medication_phases` table: (medicationId, order, name[e.g. "Induction"/"Maintenance"],
   doseAmount, intervalDays, startOffsetDays). Maps directly to ustekinumab (IV w0/w4 → SC q12w),
   adalimumab loading, GLP-1 titration ladders. Keep `isInitialLoadingDose` as a derived flag
   during migration.

4. **Put PK parameters on the drug catalog.** BioShot's `PkCalculator` is parameterized but
   `DrugEntity`/presets carry no constants. Add `halfLifeHours`, `absorptionHalfLifeHours`,
   `bioavailability`, `route/form`, `category` (BIOLOGIC vs GLP1) to `drugs`. For biologics,
   subcutaneous absorption is slow (days) and half-lives run 2–3 weeks; the 1-compartment model
   is acceptable for estimation but per-drug params + a therapeutic-window concept (`Cmin`/
   `Cmax` shading, roadmap phase 7) matter more than Shotsy's GLP-1-tuned constants. Shotsy's
   "daily average level" export column is a reasonable derived metric to keep.

5. **Upgrade the site enum toward Shotsy's granularity + UNKNOWN.** Observed Shotsy sites:
   abdomen upper/mid/lower × left/right, thigh L/R, arm L/R, plus `Unknown`. Biologic users
   (Humira/Cosentyx pens, etc.) rotate within abdomen/thigh/arm; sub-zones prevent
   lipohypertrophy at repeated-pen sites, and `Unknown` is required for imported history
   (Shotsy added it in v1.4.1 for exactly this). Also make rotation order user-configurable
   (Shotsy v1.4.1 behavior) instead of BioShot's fixed "first non-recent site."

6. **Symptom catalog + customization.** Shotsy lets users add their own side-effect names with a
   severity slider, and associates them with doses/sites. BioShot's free-text `symptomName` +
   `tags` works but blocks per-symptom analytics. Minimal path: a `symptom_catalog` table
   (user-defined names, optional severity scale) + FK from `symptom_entries`. This unlocks
   Shotsy-style "side effects per site/dose" stats and flare-pattern charts for rheum/GI visits.

7. **Keep what BioShot already exceeds Shotsy on:** inventory/lot/expiry (Shotsy has none),
   FHIR export (clinically stronger than Shotsy's CSV/PDF), explicit loading-dose support,
   on-device-only storage with no account (matches Shotsy's iOS privacy posture, which is the
   model to preserve).

8. **Interoperability note:** Shotsy's day-keyed CSV (combined `"Drug 2.5mg"` Shot cell,
   `Taken` flag, localized headers, one row per day incl. empty days) is the de-facto migration
   format — Penwise, Kairo, PepBloom, and ShotTracker all import it. If user migration from
   Shotsy is ever a goal, a Shotsy-CSV *importer* (not export) is the cheap win; BioShot's JSON
   backup + FHIR remain the primary portability story.

### Confidence summary

- **High**: CSV export schema (real file + 3 corroborating importers); storage platforms;
  feature set (official listing/site/policy); 12-site count + UNKNOWN; Taken flag semantics.
- **Medium**: internal entity shapes (inferred from export + release notes); symptom severity
  scale (1–5 numeric vs mild/mod/severe — unverified); rotation ordering internals.
- **Low/none**: Shotsy's actual database schema, class names, or sync conflict resolution —
  closed source; nothing public establishes these.
