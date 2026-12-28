# BH Notes — Software Requirements Specification (SRS) & Documentation Structure

- **Document Version:** 1.0 (Phase 1 Baseline)
- **Last Updated:** 2026-12-28
- **Status:** Baseline Complete — Pre-Implementation (zero application code written)
- **Platform:** Native Android Application (`APK`)
- **Architecture:** Offline-first single-module `:app` MVVM with manual DI (`AppContainer`)

---

## 1. Purpose & Scope

**BH Notes** is an offline-first native Android notes application designed for reliable local capture, organization, and retrieval of personal notes with no backend server, user accounts, or internet requirement in MVP.

### In Scope (MVP)
- 10 core note-management features (`F1`–`F10` below)
- Local persistence via Room `2.8.5` (SQLite) and Preferences DataStore `1.3.0`
- Light / Dark / System theme support
- Automated unit, DAO, and QA verification prior to delivery

### Out of Scope (MVP)
- Cloud sync, remote APIs, authentication, or multi-device backup
- SQLCipher database encryption (`ADR-006`)
- FTS4 full-text search virtual table (`ADR-007`, reserved for `Migration(1, 2)`)
- Rich-text formatting, attachments, reminders, or widgets

---

## 2. Functional Requirements (`F1`–`F10`)

| ID | Feature | Key Requirements | Reference |
|---|---|---|---|
| `F1` | Create notes | Create via `FAB` (`+`). Blank trimmed title & body are discarded (no DB row inserted). | `TEST_PLAN.md` (`FT-01`) |
| `F2` | Edit notes | Scrollable Title + Body editor with `imePadding()` / `navigationBarsPadding()` and `SavedStateHandle` draft recovery. | `TEST_PLAN.md` (`FT-02`) |
| `F3` | Delete notes | Destructive confirmation dialog (`ConfirmDeleteDialog`). Cancels pending auto-save, acquires per-note `Mutex`, deletes inside `NonCancellable`, records bounded numeric-ID tombstone (`max 256`, `30 min` TTL). | `ADR-010`, `DATABASE_SPEC.md` |
| `F4` | Search notes | Debounced (~200–250 ms) trimmed search combined with active category filter. Escapes SQLite `LIKE` wildcards (`%`, `_`, `\`) with `ESCAPE '\'`. | `ADR-007`, `DATABASE_SPEC.md` |
| `F5` | Pin notes | Pin/unpin important notes. Sorted `is_pinned DESC, updated_at DESC`. Pinning does **not** alter `updated_at`. | `ADR-003` |
| `F6` | Categories | Create, rename, delete categories with live `COUNT(notes.id)` counts. Case-insensitive duplicate prevention (`@ColumnInfo(NOCASE)` + transactional Unicode check). Deleting a category sets `notes.category_id = NULL` (*Uncategorized*) without changing `updated_at`. | `ADR-004`, `DATABASE_SPEC.md` |
| `F7` | Themes | Material 3 Light & Dark `ColorScheme` plus System mode persisted in singleton Preferences DataStore (`settings`) with corruption/IO recovery. | `ADR-002` |
| `F8` | Auto-save | Debounced save (~400–600 ms) + `NonCancellable` flush on `onPause`/`onStop`/Back. Targeted `UPDATE ... WHERE id = :id` only (no `REPLACE`). Stale `0`-row update flips to `DELETED`, shows `"This note was deleted"`, and navigates home. | `ADR-010`, `DATABASE_SPEC.md` |
| `F9` | Timestamps | Store UTC epoch millis (`Long`); display formatted **Created** and **Modified** dates in editor and modified date on cards. `updated_at` changes **only** on `title`/`body` edits. | `ADR-003` |
| `F10` | Persistence | Notes, categories, pin state, and theme survive process death and cold restart. Exported Room schema (`1.json`); no `fallbackToDestructiveMigration()` in release. | `DATABASE_SPEC.md` |

---

## 3. Non-Functional Requirements

### 3.1 Tech Stack & Compatibility (`ADR-002`)
- **Language / Build:** Kotlin `2.3.20`, KSP `2.3.15+`, AGP `8.13.x`, JDK `17+`
- **UI & Navigation:** Jetpack Compose BOM `2026.12.00` (Material 3), Navigation Compose `2.10.2`, Lifecycle `2.11.1`
- **Storage:** Room `2.8.5` (`androidx.room`, WAL mode, `exportSchema = true`), Preferences DataStore `1.3.0`
- **SDK Assumption:** `minSdk 24` (confirm `compileSdk` / `targetSdk` when `ADR-011` build path is selected)

### 3.2 Data Integrity & Input Limits (`ADR-009`)
- UTF-8 byte-size validation enforced before DB writes:
  - `title`: ≤ 1 KB UTF-8 bytes
  - `body`: ≤ 512 KB UTF-8 bytes (guards against SQLite `CursorWindow` ~2 MB limit)
  - `category.name`: trimmed, ≤ 50 chars / 200 UTF-8 bytes

### 3.3 Security & Privacy (`ADR-005`, `ADR-006`, `ADR-008`)
- Zero unnecessary permissions (no `INTERNET`, no external storage).
- `android:exported="false"` on all components except the launcher `Activity`.
- `android:allowBackup="false"` with explicit `dataExtractionRules` (API 31+) and `fullBackupContent` (API 24–30) excluding `bh_notes.db`, `-wal`, `-shm`, and DataStore `settings`.
- Parameterized Room queries only; never log note titles, bodies, or search queries to Logcat.
- Android OS sandbox + device FBE for MVP (SQLCipher deferred); screenshots/recents allowed (`FLAG_SECURE` off).
- Release builds: `debuggable = false`, R8 enabled.

### 3.4 Accessibility & UX
- Minimum `48×48 dp` touch targets and `contentDescription` on icon buttons.
- Dynamic card heights (`heightIn(min = ...)`) to support large system font scaling.
- Distinct empty states (*no notes*, *empty category*, *no search results*) and non-blocking `Snackbar` errors.

---

## 4. Planned Screens & Navigation

| Route | Screen | Key Components |
|---|---|---|
| `home` | `NotesListScreen` | TopAppBar, `SearchInputBar`, `CategoryChipRow`, `NoteCard` (`Pinned`/`Others`), `EmptyStateView`, `FAB` |
| `editor?noteId={noteId}` | `NoteEditorScreen` | TopAppBar (Back, Pin, Category picker, Delete, `SaveStatusBadge`), Title/Body fields, timestamp footer |
| `categories` | `CategoryManageScreen` | Category list with `noteCount`, Add/Rename dialog, `ConfirmDeleteDialog` |
| *(Modal)* | `CategoryPickerSheet` | `ModalBottomSheet` for assigning/clearing category in editor |

---

## 5. Documentation Structure (`README.md` & `docs/`)

```text
BH Notes/
├── README.md                       # [EXISTS] Project overview, MVP features, doc index, blocker note
└── docs/
    ├── REQUIREMENTS_SRS.md         # [EXISTS] Phase 1 SRS & documentation layout (this file)
    ├── DATABASE_SPEC.md            # [EXISTS] Final Room/SQLite v1 schema, DAO contract & DB-01..12
    ├── DECISIONS.md                # [EXISTS] ADR-001 through ADR-011
    ├── TEST_PLAN.md                # [EXISTS] Acceptance criteria & 31-case QA matrix (UNTESTED)
    ├── IMPLEMENTATION_PLAN.md      # [EXISTS] Build/RAM feasibility & Phase 4–5 sequencing
    ├── TASK_BOARD.md               # [EXISTS] DevForce phase & task status tracker
    ├── ARCHITECTURE.md             # [PLANNED · Phase 2] Technical Architecture Document (P2-01)
    ├── INSTALLATION.md             # [PLANNED · Phase 9] Dev environment & APK build steps (post ADR-011)
    ├── TROUBLESHOOTING.md          # [PLANNED · Phase 9] Common build, Room & runtime fixes
    └── CHANGELOG.md                # [PLANNED · Phase 9–10] Release notes & version history
```

---

## 6. Dependencies, Assumptions & Open Blocker

- **Key Assumptions:**
  - `minSdk = 24` covers target devices.
  - Device locale formats UTC epoch timestamps in UI.
  - Default theme follows `SYSTEM` until changed by the user.
- **Open Blocker (`ADR-011`):** Host Termux `aarch64` environment lacks JDK, Gradle, Kotlin compiler, Android SDK, and `aapt2` (~2.7 GiB free RAM). Phase 4 build verification and Phase 10 APK delivery require either:
  - **Path A (Recommended):** External `x86_64` CI (e.g., GitHub Actions) or Android Studio.
  - **Path B (Fallback):** User-approved local Termux toolchain install with native `aapt2` override and `-Xmx1024m`.

---

## 7. Document Change Log

| Date | Version | Author | Notes |
|---|---|---|---|
| 2026-12-28 | 1.0 | DocumentationWriter | Initial Phase 1 SRS & repository documentation structure aligned with `DATABASE_SPEC.md`, `DECISIONS.md`, `TEST_PLAN.md`, and `IMPLEMENTATION_PLAN.md`. |
