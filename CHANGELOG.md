# Changelog

All notable changes to **BH Notes** are documented in this file.

---

## [1.0.0-beta.1] — 2026-12-28 (Pre-release · Debug Build)

**CI Run:** [`#52337609608`](https://github.com/BilalHaiderID/bh-notes/actions/runs/52337609608) (`success`, 1m43s on `ubuntu-latest`)  
**Debug APK SHA-256:** `77c7451e3a135b171b9f5bb29fb760499d12f614e8f53469a4589e94410e5487`  
**Room Schema Identity Hash:** `c23763157b76d595310932db4f53d29b`

### Added — Application & Features
- Offline-first native Android notes app (`com.bhnotes.app`) using Kotlin `2.3.20`, Jetpack Compose BOM `2026.03.00` (Material 3), Room `2.8.5` (WAL mode), Preferences DataStore `1.3.0`, Navigation Compose `2.9.6`, Lifecycle `2.9.4`, and manual DI (`AppContainer`).
- All 10 core features: Create (blank discard), Edit (`SavedStateHandle` draft recovery + `imePadding()`), Delete with confirmation, Search (220 ms debounced + escaped `LIKE`), Pin (`updated_at` unchanged), Categories (`COUNT(notes.id)`, transactional Unicode duplicate check, `ON DELETE SET NULL`), Light/Dark/System themes, Auto-save (500 ms debounce + `NonCancellable` flush + bounded numeric-ID tombstone `256` / `30 min`), Created/Modified timestamps, and cold-restart persistence.
- Exported and committed Room v1 schema at `app/schemas/com.bhnotes.app.data.local.db.BhNotesDatabase/1.json`.
- GitHub Actions CI workflow (`.github/workflows/android-build.yml`) with `permissions: contents: read`, SHA-pinned actions, and 14-day artifact retention.
- Complete project documentation under `docs/` (SRS, Architecture, Database Spec, ADRs, Test Plan, Installation, Troubleshooting, Code Review, Contract Audit, Security Review, Build Solutions, Delivery Report, and Task Board).

### Fixed — Review, Build & Test Verification
- **Phase 6 Code Review (`C1`, `M1`–`M5`, `CA-01`–`CA-06`):** Resolved `NoteEditorUiState.NEW_NOTE_ID` reference, `KEY_LAST_PERSISTED_REVISION` process-death draft restore, async quick-create input clearing, mid-`CREATING` pin/category delta sync & rollback, double `imePadding()` & timestamp truncation, double-tap Back guard, stale `savedStateHandle` cleanup, external `note == null` deletion handling, and atomic dialog error updates.
- **CI Dependency Alignment (`444f15c`):** Aligned Compose BOM (`2026.03.00`), Lifecycle (`2.9.4`), and Navigation (`2.9.6`) with AGP `8.13.0` / `compileSdk 36`.
- **Unit Test Fixes (`d72404d`, `49587ed`):** Fixed `CategoryNameTooLong(50, 200)` constructor call and switched event collectors in `ViewModelIntegrationTest` to `UnconfinedTestDispatcher(testScheduler)` with full failure logging.

### Security Hardening (Static Verified)
- `SEC-M1` / `SEC-M2`: Explicit `permissions: contents: read` and full 40-char SHA-pinned GitHub Actions.
- `SEC-L1`: Excluded `bh_notes.db`, `-wal`, `-shm`, `-journal`, and `settings.preferences_pb` in both API 24–30 and API 31+ backup rules (`allowBackup="false"`).
- `SEC-L2`: Stripped `Log.v`, `Log.d`, and `Log.i` in release ProGuard rules.
- `SEC-L3`: Excluded `*.jks`, `*.keystore`, `keystore.properties`, and `local.properties` in `.gitignore`.
- `SEC-L4`: Added `retention-days: 14` on CI artifact uploads.

### Verification Status
- `:app:assembleDebug` — **PASS**
- `:app:testDebugUnitTest` — **PASS (16/16)**
- Room `1.json` schema check (`DB-01`) — **PASS**
- Instrumented tests (`BhNotesDatabaseTest`, `BhNotesUiTest`) — **PENDING** (not yet run on device/emulator)
- Runtime security tests (`SEC-01`–`03`, `SEC-RT-01`–`04`) — **PENDING**
- Signed release APK — **PENDING** (only debug APK attached to this pre-release)
