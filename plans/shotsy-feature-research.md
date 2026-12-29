# Shotsy App — Feature, UI & User Flow Research (for BioShot adaptation)

**Date:** 2026-12-14 · **Sources:** shotsyapp.com (home, /glp-1-tracker, /free-glp-1-tracker, /glp-1-side-effects-tracker, medication-specific pages), US App Store listing (v3.4.2, Nov 17 2026), Google Play listing (com.shotsy.app), ScreensDesign UI breakdown, third-party reviews (longeviters.com, mingo.fit, peptidetrackertracker.com, kapiglp.com, getglpme.com).

> **BioShot adaptation constraints (user-directed):** BioShot is a **local-only, single-user Android app**. It must NOT include user accounts, authentication, cloud sync, or any payment/subscription tiers — every feature is free and local. Sections below describing Shotsy accounts, iCloud/Firebase sync, paywalls, and Shotsy+ gating are documented for reference only and are **excluded from the BioShot adaptation** (see §5).

**Product summary:** iOS + Android GLP-1 medication tracker. 1M+ downloads, 4.8★ (35K+ App Store ratings), 4.7★ Google Play. Freemium: core logging/reminders/site rotation/side effects/weight charts free; Shotsy+ subscription ($9.99–14.99/mo, $39.99–59.99/yr US) adds estimated medication-level chart, health-platform sync, some advanced exports.

---

## 1. Feature Set (complete inventory)

### 1.1 Dose / Shot Logging (core)
- One-tap logging of injections (and daily pills on iOS) with fields: **date, time, medication name, dosage strength, injection site, notes**.
- Full medication history (Shot History) — chronological log of every injection, reviewable in a history list.
- **Multiple simultaneous medications**, each with its own schedule.
- **Custom/compounded doses** supported (brand + compounded semaglutide/tirzepatide; arbitrary dose amounts, e.g. custom mg steps).
- Medication catalog: semaglutide (Ozempic, Wegovy, Rybelsus, Wegovy Pill), tirzepatide (Mounjaro, Zepbound), liraglutide (Saxenda, Victoza), dulaglutide (Trulicity), + custom. Switching medications preserves history.
- Dose colors match packaging per medication (e.g. Zepbound dose colors) — a nice identity touch.
- Positive reinforcement: confetti burst + encouraging words after logging a shot ("Keep going! Small steps. Big changes.").
- Scheduling feature includes **late-dose policies** (rules for handling missed/delayed doses, so schedule doesn't silently break).
- Future scheduled doses are NOT auto-marked taken; user taps to confirm the jab as taken (change introduced in v2.0.0 — deliberate anti-fabrication design).
- Calendar view of doses: tap calendar to manage doses, "Today" button, mark scheduled/future doses.

### 1.2 Scheduling, Reminders, Widgets
- Set precise day+time schedules: weekly injections, daily oral, or other interval-based schedules.
- **Countdown to next dose** (days/hours) prominent on dashboard.
- **Reminders / next-dose notifications** (customizable day & time; simple, feed into history/schedule/progress data).
- **Home-screen widgets**: Next Shot/Next Jab countdown widget; Estimated Levels widget (Shotsy+); Progress widget (made free in v3.4.0).
- Reminders feed dose history, schedule, and progress charts (single source of truth).
- Known issue reported in Play release notes: "shot reminders that sometimes stopped" — reminder reliability is a real engineering concern.

### 1.3 Injection Site Rotation
- **Visual body map** of injection sites (website describes "simple visual map"); tracks where you injected and **suggests the next site** ("always knows which site is up next").
- Rotation covers abdomen, thighs, upper arms; guides say log records "12 distinct sites" across abdomen/thighs/upper arms.
- Site history visible in calendar/charts; **progress analytics can be split by injection site** (compare outcomes per site).
- Side effects can be associated with injection sites (site reactions, soreness notes per injection).
- Content strategy note: Shotsy's SEO guides emphasize "rotate the exact spot, not the region" — site granularity matters to users.

### 1.4 Side Effect / Symptom Tracking
- Built-in symptom list (nausea, vomiting, diarrhea, constipation, fatigue, headache, appetite changes, injection-site reactions…) **plus fully custom symptoms** (users add their own).
- **Severity ratings** — reviewers describe a slider bar ("how much I have the side effect"); severity + free-form notes per entry.
- Every entry auto-timestamped (date + time).
- **Same timeline as doses**: symptoms sit on the dose timeline so dose changes align visibly with symptom flares; "days since last shot" visible on timeline.
- Side effects overlaid on the **estimated medication level chart** (see if symptoms cluster at certain points in the PK curve).
- **Side effects calendar** — day-by-day month view, streaks/gaps visible at a glance.
- Side effects charted over time (added in v2.0.0 "Results" screen).
- Comparison by injection site and by dose level ("which injection site is having the best results").
- Daily notes field ("out of town", "ate a special meal") — general diary alongside structured logs.

### 1.5 Weight & Health Metrics
- Manual weight logging (a few taps) + charts: weekly, monthly, all-time trend ("watch the trend, not the zigzag").
- **BMI** displayed; **goal weight with mini-goals**; weight selector card during onboarding shows calculated BMI + category ("Normal Weight").
- **Maintenance mode** (unique differentiator): after reaching goal, reframes app from weight loss to target-range maintenance (weight vs. target range chart).
- Nutrition/hydration metrics: **calories, protein, water** with per-metric charts.
- Unit settings: lbs/kg with 0/1/2 decimal precision (Settings > Measurement Units).
- Health platform integration (Shotsy+): Apple Health import (weight, calories, protein, water) on iOS; **Health Connect read-only** on Android (weight, hydration, nutrition) — "does not write to Health Connect".
- GLP-1 **Journey Recap**: shareable, motivating summary of progress (milestones, totals) for sharing.

### 1.6 Estimated Medication Levels (signature feature)
- PK-style chart of **estimated drug concentration rising after each dose and fading between doses**, computed from **published pharmacokinetic/half-life data** per medication (semaglutide ~1 week half-life; tirzepatide ~5 days; also liraglutide, dulaglutide).
- Based on user-entered dose info + generalized clinical data; explicitly framed as "an estimate for context, not a measurement"; disclaimer language throughout.
- **Multi-medication overlay**: can display multiple medications at once (for switching).
- Overlays possible: side effects on the level chart; hunger/feelings correlated to curve.
- Gated behind Shotsy+ (though one review notes free tier still showed something; paywall placement varies by version).
- Known bug class (release notes): "medication levels chart spike when clocks change" — DST handling in PK curves is a subtle correctness trap.
- Presentation: **area chart** on the Shots dashboard (level curve as filled area under dose markers).

### 1.7 Charts & Visualization (analytics)
- **Progress charts by dosage step**: weight trend broken down by dose level ("how your body responded at 0.5 mg vs 1 mg") — titration-phase coloring/grouping.
- **Progress charts by injection site**: outcome comparison per site.
- Weight trend charts (week/month/all-time) with goal line; "Jump to today" navigation control on charts.
- Side-effect charts over time; nutrition charts (calories, protein, water) with annotations (e.g. water chart annotation shows correct units ml).
- Interactive charts overall ("beautiful charts" is the brand's positioning); side effects + weight visible "in easy to read dashboard".
- Empty-state handling: dashboard is initially sparse until first shot logged (criticized in UI breakdown).

### 1.8 Dose Planning / Titration
- **Dose planning tools**: plan titration schedules and steps that match treatment (e.g. Ozempic 0.25→0.5→1→2 mg ladder published on their site with per-phase durations).
- Schedule supports interval-based plans (daily/weekly/custom).
- App "automatically adjusts tracking features based on your specific medication" (medication-driven UX).
- No dose calculator/recommendation — explicitly not medical advice; planning is user-entered.

### 1.9 Export & Sharing
- **PDF report** for care team: doses, injection sites, weight trends, side effects, charts — "doctor-ready", appointment-oriented. (PDF export notes state is cleared on Cancel — small UX detail.)
- **CSV export**: weight/water in selected units, hundredths precision on weight, includes all visible metrics (per release notes).
- **JSON export**: full backup (added ~v2.x; "contact support" historically; now in Settings).
- Settings screen owns: export, delete data, privacy controls, units, account.
- **GLP-1 Journey Recap** shareable summary (marketing/motivation angle).
- Data portability is a competitive talking point (other apps import Shotsy's CSV/JSON).

### 1.10 Customization / Personalization
- **Customizable dashboard**: add/remove/reorder metric cards (weight, water, side effects, etc.) — "easy to move things around or remove pieces… so they don't clutter".
- Multiple **color themes**; **changeable app icon** (Settings > Customise).
- Custom medications, custom doses, custom symptoms.
- Measurement units and precision settings.
- Privacy settings toggle for anonymous analytics (US iOS only; opt-out supported).

### 1.11 Accounts, Sync, Privacy — ⛔ EXCLUDED from BioShot
- iOS: data on device + user's **private iCloud** sync (no Shotsy server access; no Apple ID access). Android: data in **Google Firebase** tied to account.
- Anonymous, aggregated experience data collected (US iOS), opt-out in Privacy Settings; claim of not sending health entries through Firebase Analytics/Mixpanel/AppsFlyer/GA.
- Multi-account support with sign-out cleanup (bug-fix history around stale widgets/data after account switch).
- Family Sharing for subscriptions (iOS).
- **BioShot direction:** no accounts, no auth, no cloud sync, no analytics/telemetry. Local Room database + DataStore only; optional local JSON export/backup (already in BioShot scope). Health Connect integration is device-level (no account required) but optional — decide separately; if included, keep read-only like Shotsy.

### 1.12 What Shotsy does NOT have (gaps useful for BioShot positioning)
- No reconstitution calculator, no vial/inventory tracking, no expiration alerts, no stock counters.
- No progress photos, no body measurements (waist etc.), no body scans.
- No food/meal logging beyond calorie/protein/water totals (no photo/barcode/voice).
- No AI features, no community.
- No Wear OS, no lock-screen widgets confirmed (home-screen widgets only).
- No auto-import of Shotsy data by third parties without manual export.
- GLP-1-only domain (no biologics/autoimmune conditions, no infusion/injectable biologics like Humira with 10–20 day cycles — though the scheduling engine generalizes).

---

## 2. UI Patterns

- **Design language:** clean, modern, "beautiful charts" branding; dark-on-light data viz; per-medication dose color coding; celebratory micro-interactions (confetti on log).
- **Onboarding = quiz (22 steps):** medication selection → form (injection vs pill) → dose → schedule → goal weight (with BMI calc + slider) → paywall at the end (⛔ paywall step excluded in BioShot). Detailed medication/dose questions "build immediate trust and personalization". Setup completes in ~1 minute.
- **Dashboard (home):** medication summary cards + next-shot countdown card + estimated-level area chart + customizable metric tiles (weight/water/protein/side effects). Reorderable; empty until first log.
- **Shots screen:** Next Shot card → history list (each entry: med, dose, site, time, notes) → area chart of medication levels → calendar toggle.
- **Results/Charts screen:** weight trend (all-time + per-dose + per-site), side effects over time, nutrition charts; "Jump to today" control.
- **Logging form:** date, time, medication name, dosage strength, site picker (map), notes, Save. Slider-based severity for side effects.
- **Calendar:** month view of doses + side effects; Today button; tap future dose to mark taken; tap past entry to edit.
- **Settings:** units/precision, themes, app icon, privacy/analytics toggle, export (PDF/CSV/JSON), delete data, account management.
- **Widgets:** next-shot countdown; estimated levels; progress. (Android Glance-equivalent candidates for BioShot Phase 4.)
- **Paywall pattern:** soft paywall post-onboarding; yearly vs monthly comparison; 7-day trial; feature list (level charts, exports, sync). Free tier never time-limited ("free is the product, not a trial"). ⛔ Not adopted — BioShot has no payments; everything is free.
- **Motivation patterns:** countdown urgency, confetti rewards, Journey Recap shareable milestones, maintenance-mode reframing at goal.

---

## 3. Key User Flows

1. **First run:** quiz (medication → form → dose → schedule → goal weight/BMI) → (Shotsy: soft paywall — ⛔ omitted in BioShot) → dashboard (empty state) → log first shot → confetti → charts populate.
2. **Weekly logging loop:** reminder/notification → open app (or widget) → Next Shot card → tap to log (prefilled med/dose/date/time, pick site, optional notes/side effects) → save → celebration → history + charts + schedule advance.
3. **Site rotation:** before injection, app shows where you last injected and suggests next site → log actual site used → rotation memory preserved; analytics later compare outcomes by site.
4. **Side effect logging:** symptom picker (built-in or custom) → severity slider → optional notes → entry lands on dose timeline, side-effect calendar, and level-chart overlay.
5. **Dose change / titration:** edit schedule or plan next dose step → weight trend re-segments by dose step → prescriber conversation backed by per-dose charts.
6. **Appointment prep:** Settings → Export PDF (doses, sites, weight trends, side effects, charts) → share with care team; CSV/JSON for power users/migration.
7. **Goal reached:** switch to maintenance mode → weight vs target range chart → Journey Recap share.
8. **Switch medication:** pick new med in settings → history retained, schedules independent, level chart can show multiple meds.

---

## 4. Monetization Line (free vs paid) — ⛔ reference only, NOT adopted

| Feature | Free | Shotsy+ |
|---|---|---|
| Shot/dose logging, history, calendar | ✅ | ✅ |
| Reminders, countdown widgets (basic) | ✅ | ✅ |
| Injection site rotation | ✅ | ✅ |
| Side effect logging (severity, notes, calendar) | ✅ | ✅ |
| Weight tracking + trend charts, BMI, goals | ✅ | ✅ |
| Nutrition logging (calories/protein/water) + charts | ✅ | ✅ |
| Advanced analytics/detailed charts (per-dose, per-site) | ✅ | ✅ |
| Medication switching, custom/compounded doses | ✅ | ✅ |
| **Estimated medication level chart** | ❌ | ✅ |
| **Apple Health / Health Connect sync** | ❌ | ✅ |
| PDF export (per some reviews: paywalled), CSV/JSON | varies by version | ✅ |

Pricing (US App Store): $9.99 or $14.99/mo; $39.99 / $49.99 / $59.99 per year offers; 7-day trial. No lifetime option.

---

## 5. Implications for BioShot (biologics adaptation)

**Keep/generalize from Shotsy:**
- PK estimated-levels chart is the signature feature — BioShot's `PkCalculator` already covers this; expose it as prominently (area chart, per-medication color, DST-safe time math — Shotsy shipped a clock-change spike bug).
- One-tap logging with prefilled next dose + explicit "mark as taken" (never auto-complete).
- Dashboard countdown hero card + home-screen widgets (BioShot roadmap Phase 4 = Glance widgets; Shotsy validates the pattern).
- Injection site map with "suggest next site" memory + per-site outcome analytics (BioShot's `InjectionLogBodyMap` + this analytics angle = differentiator).
- Side effects on the same timeline as doses, severity slider, custom symptoms, month calendar view, overlay on PK curve.
- Per-dose-step chart segmentation (titration awareness) — maps directly to biologics dose escalation/loading doses.
- Maintenance mode reframing → analog: "stable disease / remission" mode for biologics.
- Doctor PDF export (doses + curves + symptoms) — BioShot already has `PdfReportExporter`; Shotsy's per-dose and per-site breakdowns are the bar.
- Late-dose policies, multi-medication independent schedules, custom medications/doses.

**Explicitly EXCLUDED from BioShot (user constraint: local-only, single-user, no payments):**
- ❌ User accounts / authentication (Shotsy's Firebase accounts on Android, iCloud on iOS).
- ❌ Cloud sync (iCloud / Firebase).
- ❌ Subscriptions, paywalls, trials, IAP — every feature is free and unlocked in BioShot (including the estimated-levels chart and health-platform sync that Shotsy+ gates).
- ❌ Analytics/telemetry, Family Sharing, shareable Journey Recap as a cloud feature (a local share-sheet summary is fine).
- Consequence: BioShot's "free vs paid" question disappears — ship the full Shotsy-equivalent feature set locally; data lives in Room/DataStore on-device with local JSON backup/restore for portability.

**Add beyond Shotsy (BioShot's edge for biologics):**
- Biologics-specific: cold-chain inventory/lot tracking, loading doses, 10–20+ day schedules, infusion vs subcutaneous distinction, biosimilars, therapeutic-window (Cmin/Cmax) shading on PK chart, low-stock refill alerts.
- Progress photos, body measurements, pain scales (already in BioShot scope; Shotsy lacks them).
- JSON backup/restore + biometric lock (BioShot Phase 6) — Shotsy's JSON export historically required support contact.

**Cautionary notes from Shotsy's bug history (release notes as evidence):**
- Reminder reliability across app updates; stale widget/account-switch data; Health-Connect imports overwriting manual entries; chart staleness after logging; DST spikes in level curves; PDF export state leaking between exports. Each is a test-worthy edge case for BioShot.
