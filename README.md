# BH Notes

![Android](https://img.shields.io/badge/Platform-Android%20API%2024%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.03.00-4285F4?logo=jetpackcompose&logoColor=white)
![Room](https://img.shields.io/badge/Room-2.8.5%20(SQLite)-003B57?logo=sqlite&logoColor=white)
![CI](https://img.shields.io/github/actions/workflow/status/BilalHaiderID/bh-notes/android-build.yml?branch=main&label=Android%20CI)

A clean, fast, **offline-first native Android notes app** built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room (SQLite)**, **Preferences DataStore**, and **MVVM** architecture — zero backend servers, zero tracking, and zero internet permission required.

> **Latest Pre-Release:** [`v1.0.0-beta.1`](https://github.com/BilalHaiderID/bh-notes/releases/tag/v1.0.0-beta.1) — Debug APK built & unit-tested via GitHub Actions CI (`16/16` unit tests passed, Room schema `1.json` verified).  
> **Honest Status:** Device/emulator instrumented tests (`androidTest`) and runtime security checks (`SEC-01`–`03`, `SEC-RT-01`–`04`) have not yet been executed on hardware.

---

## Features

- **Create & edit notes** with scrollable Title and Body fields, keyboard-safe insets (`imePadding()`), and automatic blank-note discarding.
- **Race-safe auto-save** with 500 ms debounce, `NonCancellable` flush on `ON_PAUSE`/`ON_STOP`/Back, per-note `Mutex`, and `SavedStateHandle` draft recovery across process death.
- **Delete with confirmation** — cancels pending writes immediately, awaits any in-flight insert, and uses a bounded numeric-ID tombstone (`max 256` / `30 min` TTL) to prevent deleted-note resurrection.
- **Search & filter** — 220 ms debounced search with instant clear, parameterized SQLite `LIKE ... ESCAPE '\'` (literal `%`, `_`, `\`), combined with category chips (`All`, `Uncategorized`, and custom categories).
- **Pin important notes** — sorted `is_pinned DESC, updated_at DESC` without modifying the note's content `updated_at` timestamp.
- **Categories** — create, rename, and delete with live `COUNT(notes.id)` counts, transactional Unicode-safe duplicate prevention, and `ON DELETE SET NULL` (deleted categories move notes safely to *Uncategorized*).
- **Light, Dark & System themes** — Material 3 color schemes persisted in a singleton Preferences DataStore with I/O and corruption recovery.
- **Accurate timestamps** — UTC epoch millis formatted in the device locale; `updated_at` updates **only** on title/body content edits.
- **Offline-first persistence** — Room `2.8.5` (WAL mode, exported schema [`1.json`](app/schemas/com.bhnotes.app.data.local.db.BhNotesDatabase/1.json)) with zero `fallbackToDestructiveMigration()`.

---

## Architecture

Single-module `:app` using unidirectional data flow (UDF) MVVM and manual dependency injection (`AppContainer` — zero Hilt/KAPT overhead):

```mermaid
flowchart LR
    UI["Jetpack Compose UI\n(Material 3)"] -->|User Events| VM["ViewModels\n(StateFlow + SavedStateHandle)"]
    VM -->|Calls| Repo["Repositories\n(Mutex + TombstoneStore + Validators)"]
    Repo --> Room["Room 2.8.5\n(SQLite WAL)"]
    Repo --> DS["Preferences DataStore 1.3.0\n(ThemeMode)"]
```

### Project Layout

```text
app/src/main/java/com/bhnotes/app/
├── BHNotesApp.kt                  # Application class initializing AppContainer
├── MainActivity.kt                # Edge-to-edge host + theme observer
├── di/AppContainer.kt             # Manual DI container
├── model/                         # Domain models, filters, errors & SaveStatus
├── data/
│   ├── local/db/                  # Room entities, DAOs & BhNotesDatabase (v1)
│   ├── local/prefs/               # Singleton Preferences DataStore (ThemePreferences)
│   ├── repository/                # NotesRepository, CategoryRepository, ThemeRepository
│   └── util/                      # Clock, SqlEscaper, TextValidators, TombstoneStore
└── ui/
    ├── theme/                     # Material 3 Light/Dark tokens & typography
    ├── components/                # NoteCard, SearchInputBar, CategoryChipRow, dialogs/sheets
    ├── navigation/                # BhNotesNavHost (home, editor, categories)
    ├── screens/{home,editor,categories}/
    └── util/DateFormatters.kt
```

---

## Tech Stack (Verified in CI)

| Component | Version |
|---|---|
| AGP / Gradle | `8.13.0` / `8.13` |
| Kotlin / KSP | `2.3.20` / `2.3.15` |
| SDK Levels | `minSdk 24` · `compileSdk 36` · `targetSdk 36` |
| Jetpack Compose BOM | `2026.03.00` (Material 3) |
| Navigation Compose | `2.9.6` |
| Lifecycle / ViewModel Compose | `2.9.4` |
| Room (SQLite) | `2.8.5` (`exportSchema = true`) |
| Preferences DataStore | `1.3.0` |
| Coroutines / Turbine | `1.10.2` / `1.2.1` |

---

## Download & Install

1. Download **`app-debug.apk`** from the [Releases page](https://github.com/BilalHaiderID/bh-notes/releases/tag/v1.0.0-beta.1).
2. Verify SHA-256 (for `v1.0.0-beta.1`):
   ```text
   77c7451e3a135b171b9f5bb29fb760499d12f614e8f53469a4589e94410e5487  app-debug.apk
   ```
3. Install on an Android 7.0+ (`API 24+`) device via file manager or:
   ```bash
   adb install app-debug.apk
   ```

> **Note:** `v1.0.0-beta.1` ships a **debug APK** (`com.bhnotes.app.debug`). A signed release APK requires generating your own keystore locally (never commit `*.jks`/`*.keystore` files).

---

## Build from Source

Requires **JDK 17+** and **Android SDK Platform 36**:

```bash
git clone https://github.com/BilalHaiderID/bh-notes.git
cd bh-notes

# Build Debug APK
gradle --no-daemon :app:assembleDebug

# Run JVM Unit Tests
gradle --no-daemon :app:testDebugUnitTest
```

See [docs/INSTALLATION.md](docs/INSTALLATION.md) for Android Studio, GitHub Actions CI, and Termux `aarch64` setup details.

---

## Security & Privacy Highlights

- **Zero unnecessary permissions** — no `INTERNET`, no external storage access.
- **Strict backup exclusions** — `android:allowBackup="false"` plus explicit API 24–30 & API 31+ exclusions for `bh_notes.db`, `-wal`, `-shm`, `-journal`, and `settings.preferences_pb`.
- **SQL & input hardening** — 100% parameterized Room queries, single-pass `LIKE` wildcard escaping, and UTF-8 byte-size validation (`title` ≤ 1 KB, `body` ≤ 512 KB, `category` ≤ 50 chars / 200 B).
- **Zero sensitive logging** — ProGuard strips `Log.v`, `Log.d`, and `Log.i` in release builds; no note content is ever logged.
- **Hardened CI workflow** — `permissions: contents: read`, SHA-pinned GitHub Actions, and 14-day artifact retention.

See [docs/SECURITY_REVIEW_P7.md](docs/SECURITY_REVIEW_P7.md) for the full static security audit and residual limitations (OS sandbox + FBE only; no SQLCipher in MVP; runtime checks pending device test).

---

## Verification Status

| Check | Status | Details |
|---|---|---|
| Debug Build (`:app:assembleDebug`) | **PASS** | GitHub Actions Run [`#52337609608`](https://github.com/BilalHaiderID/bh-notes/actions/runs/52337609608) |
| JVM Unit Tests (`:app:testDebugUnitTest`) | **PASS (16/16)** | `RepositoryLogicTest` + `ViewModelIntegrationTest` |
| Room Schema Export (`DB-01`) | **PASS** | [`1.json`](app/schemas/com.bhnotes.app.data.local.db.BhNotesDatabase/1.json) (`identityHash: c23763157b76d595310932db4f53d29b`) |
| Static Code Review (Phase 6) | **APPROVED** | [docs/CODE_REVIEW_P6.md](docs/CODE_REVIEW_P6.md) |
| Static Security Review (Phase 7) | **HARDENING VERIFIED** | [docs/SECURITY_REVIEW_P7.md](docs/SECURITY_REVIEW_P7.md) |
| Instrumented Tests (`androidTest`) | **PENDING** | `BhNotesDatabaseTest`, `BhNotesUiTest` not yet run on emulator/device |
| Runtime Security (`SEC-01`–`03`, `SEC-RT-01`–`04`) | **PENDING** | Documented in [docs/TEST_PLAN.md](docs/TEST_PLAN.md) |

---

## Documentation Index

- [docs/REQUIREMENTS_SRS.md](docs/REQUIREMENTS_SRS.md) — Functional & non-functional requirements (`F1`–`F10`)
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Architecture, state machine & package layout
- [docs/DATABASE_SPEC.md](docs/DATABASE_SPEC.md) — Final Room/SQLite v1 schema & DAO contract
- [docs/DECISIONS.md](docs/DECISIONS.md) — Architecture & policy ADRs (`ADR-001`–`ADR-011`)
- [docs/TEST_PLAN.md](docs/TEST_PLAN.md) — Acceptance criteria, automated suites & runtime security plan
- [docs/CODE_REVIEW_P6.md](docs/CODE_REVIEW_P6.md) & [docs/CONTRACT_AUDIT.md](docs/CONTRACT_AUDIT.md) — Phase 6 reviews
- [docs/SECURITY_REVIEW_P7.md](docs/SECURITY_REVIEW_P7.md) — Phase 7 security audit & hardening table
- [docs/INSTALLATION.md](docs/INSTALLATION.md) & [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) — Setup & troubleshooting
- [docs/DELIVERY_REPORT.md](docs/DELIVERY_REPORT.md) & [docs/TASK_BOARD.md](docs/TASK_BOARD.md) — Final report & tracker
- [CHANGELOG.md](CHANGELOG.md) — Release notes

---

*Planned, designed, implemented, reviewed, and built by the **DevForce** AI software engineering team.*
