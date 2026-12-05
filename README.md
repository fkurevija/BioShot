# BioShot 💉📊

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Platform" />
  <img src="https://img.shields.io/badge/MinSdk-26%2B-blue?style=for-the-badge" alt="MinSdk" />
  <img src="https://img.shields.io/badge/Kotlin-2.0+-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Compose" />
  <a href="https://github.com/fkurevija/BioShot/actions/workflows/ci.yml"><img src="https://github.com/fkurevija/BioShot/actions/workflows/ci.yml/badge.svg" alt="Tests" /></a>
  <img src="https://img.shields.io/badge/License-Proprietary-red.svg?style=for-the-badge" alt="License" />
  <img src="https://img.shields.io/badge/CI-passing-success?style=for-the-badge&logo=githubactions&logoColor=white" alt="CI" />
</p>

**BioShot** is an advanced, privacy-first Android application designed for tracking biologic therapies (autoimmune, inflammatory, and chronic conditions) and GLP-1 peptide treatments. It combines pharmacokinetic (PK) blood concentration modeling, interactive body site rotation maps, symptom flare diaries, and weight/health metrics tracking into a sleek Material 3 experience.

---

## 📑 Table of Contents
- [Key Features](#-key-features)
- [Architecture & Tech Stack](#-architecture--tech-stack)
- [Pharmacokinetic (PK) Modeling](#-pharmacokinetic-pk-modeling)
- [Project Structure](#-project-structure)
- [Getting Started & Building](#-getting-started--building)
- [Testing & Code Coverage](#-testing--code-coverage)
- [License](#-license)

---

## 🚀 Key Features

<p align="center">
  <img src="docs/screenshots/dashboard.png" alt="BioShot dashboard - next-dose countdown" width="260" />
  <img src="docs/screenshots/setup-wizard.png" alt="BioShot medication setup wizard" width="260" />
</p>
*Dashboard (medication and next-dose countdown) and medication setup wizard.*

<p align="center">
  <img src="docs/screenshots/medications.png" alt="My Medications" width="200" />
  <img src="docs/screenshots/body-map.png" alt="Injection and site rotation" width="200" />
  <img src="docs/screenshots/symptoms.png" alt="Symptom diary" width="200" />
</p>
*Medication library, injection site rotation map, and symptom diary.*

- **Pharmacokinetic (PK) Simulation**: 1-compartment open pharmacokinetic model (`PkCalculator`) estimating active drug concentration curves (`mg` remaining) over time based on drug half-life and absorption rates.
- **Interactive Body Site Map**: Visual anatomical body site rotation tracker (`InjectionLogBodyMap`) ensuring proper site rotation to prevent lipohypertrophy and ensure optimal absorption.
- **Dual-Therapy Preset Engine**: Built-in presets for major Biologics (Humira, Stelara, Dupixent, Enbrel) and GLP-1 Peptides (Wegovy, Mounjaro, Ozempic) with support for **Loading Doses** and cold-chain **Inventory/Lot Tracking**.
- **Health & Symptom Metrics Tracker**: Track weight, BMI, body fat percentage, waist measurements, pain scales, and symptom flare diaries.
- **Clinical Doctor Export**: Generate and share professional PDF reports combining dose history, PK concentration curves, and symptom logs for clinical visits.

---

## 🛠️ Architecture & Tech Stack

BioShot follows **Clean Architecture** principles and **MVVM** design patterns:
- **UI**: Jetpack Compose, Material 3, Material Icons Extended, Dynamic Color.
- **State Management**: Kotlin Coroutines & `StateFlow`.
- **Local Database**: Room Database with robust pre-migration backups and safe schema migrations (`v1` to `v4`).
- **Testing**: JUnit 4, Kotlin Coroutines Test, JaCoCo Code Coverage.

- **Hardening seams**: `BackupCoordinator` is the single owner of the database path, schema version, pre-migration backup and transactional import (Room tables plus DataStore settings); injectable use cases own backup, import and reminder rescheduling; Navigation 3 owns destination/back stack and the medication edit target.


---

## 📈 Pharmacokinetic (PK) Modeling

BioShot models serum concentration over time using first-order absorption and elimination equations:

$$C(t) = \frac{F \cdot \text{Dose} \cdot k_a}{V_d \cdot (k_a - k_{el})} \cdot \left( e^{-k_{el} \cdot (t - t_{\text{dose}})} - e^{-k_a \cdot (t - t_{\text{dose}})} \right)$$

---

## 📁 Project Structure

```
com.combustiblelemonlabs.bioshot/
├── core/
│   ├── database/       # Room Entities, DAOs, Repositories, Migrations
│   ├── model/          # Domain data classes & enums
│   ├── notifications/  # Notification scheduler & workers
│   ├── pk/             # Pharmacokinetic calculation engine
│   └── schedule/       # Recurrence & dosing schedule engine
└── feature/
    ├── chart/          # PK concentration curve charts
    ├── dashboard/      # Hero card, countdown timer, health tracker
    ├── log/            # Interactive body map & injection logger
    ├── medication/     # Medication setup wizard & biologic presets
    ├── navigation/     # NavGraph & screens
    ├── settings/       # Doctor PDF export & app preferences
    └── symptom/        # Symptom diary & flare tracking
```

---

## ⚙️ Getting Started & Building

### Prerequisites

- **Android Studio** Koala (2024.1.1) or Ladybug (2024.2.1) or newer
- **JDK 17** or later (bundled with Android Studio)
- **Android SDK** with API 26+ (minimum) and API 35 (target)
- An **emulator** or **physical Android device** with USB debugging enabled

### Steps

1. Clone the repository:

   ```bash
   git clone https://github.com/fkurevija/BioShot.git
   cd BioShot
   ```

2. Open the project in **Android Studio** (Koala / Ladybug or newer).

3. Sync project with Gradle files (click "Sync Now" in the notification bar, or run `./gradlew androidDependencies`).

4. Build and run on your emulator or physical device:

   ```bash
   ./gradlew assembleDebug
   ./gradlew installDebug
   ```

5. For signed release builds, configure signing in `app/build.gradle.kts` and run:

   ```bash
   ./gradlew assembleRelease
   ```

---


## 🩺 Troubleshooting

### Build fails with "SDK location not found"

Create a `local.properties` file in the project root pointing to your Android SDK:

```properties
sdk.dir=/path/to/Android/Sdk
```

On Windows: `sdk.dir=C:\\Users\\<you>\\AppData\\Local\\Android\\Sdk`

### Gradle sync fails

- Ensure you have a stable internet connection for the initial Gradle download.
- Run `./gradlew --stop` then re-import the project in Android Studio.
- If using a proxy, configure it in `gradle.properties`.

### App crashes on launch

- Check Logcat in Android Studio for the stack trace.
- Ensure your device/emulator runs API 26 or higher.
- Verify you installed the debug build (`installDebug`), not a release build.

### Tests fail

- Run `./gradlew testDebugUnitTest --info` for verbose output.
- Ensure JVM memory is sufficient: add `-Xmx2048m` to `gradle.properties` if needed.

---

## 🧪 Testing & Code Coverage

BioShot features a robust unit test suite covering PK math, scheduling engines, and data formatters.

- Run unit tests:
  ```bash
  ./gradlew testDebugUnitTest
  ```
- Generate JaCoCo code coverage report:
  ```bash
  ./gradlew app:jacocoTestReport
  ```
  *(HTML report output: `app/build/reports/jacoco/jacocoTestReport/html/index.html`)*

---

## 🤖 AI Disclosure

Portions of this codebase, documentation, or tests were generated or refactored with the assistance of AI tools (e.g. GitHub Copilot, Claude, ChatGPT). All AI-generated outputs have been reviewed, tested, and verified by human maintainers.

---

## 📄 License

This software is proprietary and all rights are reserved by the copyright holder. No license or other permission is granted. See [NOTICE](NOTICE) for the full notice.
