# Changelog

All notable changes to **BH Notes** are documented in this file.

> **Verification Notice:** No APK build, KSP schema export (`1.json`), unit test, instrumented UI test, or runtime security test has been executed locally yet because the host lacks JDK 17+, Gradle, Kotlin compiler, Android SDK, and `aapt2` (`ADR-011`). All code items below are **static / uncompiled** until verified via GitHub Actions CI or Android Studio.

---

## [0.1.0-unreleased] — 2026-12-28

### Added — Documentation & Architecture (Phases 1–2, 9)
- `README.md` — Project overview, MVP scope, documentation index, and build blocker status.
- `docs/REQUIREMENTS_SRS.md` — Consolidated Phase 1 SRS (`F1`–`F10`, NFRs, UTF-8 byte caps, screen routes).
- `docs/ARCHITECTURE.md` — Single-module `:app` offline-first MVVM architecture & state-machine contracts.
- `docs/DATABASE_SPEC.md` — Final Room/SQLite v1 schema (`categories`, `notes`), explicit indexes, `COUNT(n.id)`, `ON DELETE SET NULL`, `updated_at` rules, and bounded tombstone spec.
- `docs/DECISIONS.md` — Architecture & Policy Decision Log (`ADR-001`–`ADR-011`).
- `docs/IMPLEMENTATION_PLAN.md` & `docs/BUILD_SOLUTIONS.md` — Feasibility, Phase 4–5 sequencing, and verified toolchain solutions.
- `docs/TEST_PLAN.md` — Acceptance criteria & test matrix (`FT-01`–`10`, `DB-01`–`12`, `EC-01`–`06`, `SEC-01`–`03`, all `UNTESTED`).
- `docs/INSTALLATION.md` & `docs/TROUBLESHOOTING.md` — Setup/build guide (CI, Android Studio, Termux fallback) and troubleshooting guide.
- `docs/CODE_REVIEW_P6.md`, `docs/CONTRACT_AUDIT.md`, `docs/SECURITY_REVIEW_P7.md` — Static review and audit reports.

### Added — Android Application Source (Phases 4–5, Uncompiled)
- Gradle & CI setup (`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `.gitignore`, `.github/workflows/android-build.yml`).
- Manifest, backup exclusions (`data_extraction_rules.xml`, `backup_rules.xml`), resources (`strings.xml`, `themes.xml`), `BHNotesApp`, `MainActivity`, and manual DI `AppContainer`.
- Room v1 layer: `CategoryEntity`, `NoteEntity`, `CategoryDao`, `NoteDao`, `BhNotesDatabase`, and `BhNotesDatabaseTest`.
- Domain/data layer: models, `Clock`, `TextValidators`, `SqlEscaper`, `TombstoneStore` (`max 256` / `30 min` TTL), `ThemePreferences` (singleton DataStore), repositories (`NotesRepository`, `CategoryRepository`, `ThemeRepository`), and `RepositoryLogicTest`.
- Jetpack Compose Material 3 UI layer (19 files): Light/Dark theme tokens, reusable components, `HomeViewModel`/`NotesListScreen`, `NoteEditorViewModel`/`NoteEditorScreen`, `CategoryViewModel`/`CategoryManageScreen`, and `BhNotesNavHost`.
- Prepared test suites (`ViewModelIntegrationTest`, `BhNotesUiTest`, `UNTESTED`).

### Fixed — Phase 6 Code Review & Contract Audit (`#24`)
- Fixed `C1` compile error in `BhNotesNavHost.kt` (`NoteEditorUiState.NEW_NOTE_ID`).
- Fixed `M1`/`CA-01` process-death draft restore by persisting `KEY_LAST_PERSISTED_REVISION` in `SavedStateHandle`.
- Fixed `M2` quick-create category input clearing before async validation completes.
- Fixed `M3`/`CA-02`/`CA-03` mid-`CREATING` pin/category delta sync and rollback on failure.
- Fixed `CA-04` stale deleted `categoryId` cleanup in `SavedStateHandle`, `CA-05` external delete handling when `observeNoteById` emits `null`, and `CA-06` atomic dialog state update.
- Fixed `M4` double `imePadding()` & timestamp footer weights in `NoteEditorScreen.kt`.
- Fixed `M5` double-tap Back guard (`isClosing` + `Lifecycle.State.RESUMED`).
- Minor polish: TalkBack pin icon label, instant clear-search bypass, shared `DateFormatters.formatDateTime()`.

### Security & Build Hardening — Phase 7 (`#25`, Static Only)
- `SEC-M1`: Added `permissions: contents: read` to `.github/workflows/android-build.yml`.
- `SEC-M2`: Pinned all 4 GitHub Actions to verified full commit SHAs (`git ls-remote`).
- `SEC-L1`: Added `bh_notes.db-journal` exclusion to `data_extraction_rules.xml` and `backup_rules.xml`.
- `SEC-L2`: Added `Log.i` stripping to `app/proguard-rules.pro`.
- `SEC-L3`: Verified `.gitignore` excludes `*.jks`, `*.keystore`, `keystore.properties`, and `local.properties`.
- `SEC-L4`: Added `retention-days: 14` on CI artifact uploads.
- Build config fixes (`#22`): Migrated `app/build.gradle.kts` to `kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }`, updated CI to `-Xmx3072m` with explicit `platforms;android-36`, and corrected the commented Termux `aapt2` path in `gradle.properties`.
