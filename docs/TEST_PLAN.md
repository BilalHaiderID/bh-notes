# BH Notes — Acceptance Criteria & QA Test Plan (v1.0)

- **Task:** `#9` (Phase 1 — Requirements Analysis / QA Planning)
- **Status:** `COMPLETED` (Plan delivered; all test cases are currently **`UNTESTED`** because no app code exists yet)
- **Owner:** SoftwareTester (Senior QA Engineer)
- **Aligned With:** [DATABASE_SPEC.md](./DATABASE_SPEC.md) (`DB-01`–`DB-12`), [DECISIONS.md](./DECISIONS.md) (`ADR-001`–`ADR-011`)

---

## 1. Acceptance Criteria (All 10 Core Features)

| # | Core Feature | Acceptance Criteria (Pass Conditions) | Linked DB / ADR |
|---|---|---|---|
| **F1** | **Create notes** | Tapping `+` FAB opens `editor?noteId=-1L`. Typing a non-blank trimmed title or body persists a new row with `created_at = updated_at = now`. Backing out when **both** trimmed title and body are blank creates **zero** DB rows. | `ADR-009`, `DB-05`, `DB-07` |
| **F2** | **Edit notes** | Editing `title` and/or `body` updates the existing row in place (`UPDATE ... WHERE id = :id`, no duplicate row, no `REPLACE`) and updates `updated_at`. Opening/closing without edits skips `UPDATE` and leaves `updated_at` unchanged. | `ADR-003`, `DB-05`, `DB-08` |
| **F3** | **Delete notes with confirmation** | Delete always shows `ConfirmDeleteDialog`. Canceling leaves note untouched. Confirming cancels any pending debounce save, awaits any in-flight initial `INSERT`, deletes the row, adds numeric `noteId` to bounded tombstone (`max 256`, `30 min` TTL), and removes the card from the feed. No deleted note is ever resurrected. | `ADR-010`, `DB-08`–`DB-11` |
| **F4** | **Search notes** | Search input trims whitespace, debounces (~200–250ms), matches `title` and `body` case-insensitively (ASCII `LIKE`), **escapes literal `%`, `_`, `\`** (`ESCAPE '\'`), and combines accurately with the active category filter (`All`, `Uncategorized`, or specific category). Empty results display a dedicated empty state with a clear-search action. | `ADR-007`, `DB-06` |
| **F5** | **Pin important notes** | Pin toggle moves note to/from the *Pinned* section at the top (`is_pinned DESC, updated_at DESC`) both from `NoteCard` quick action and from `NoteEditorScreen`. Toggling pin leaves `updated_at` **unchanged**. | `ADR-003`, `DB-05` |
| **F6** | **Organize notes into categories** | Users can create, rename, and delete categories, assign/clear a note's category (`CategoryPickerSheet`), and filter the feed by category chip. Duplicate names are rejected case-insensitively (ASCII + Unicode via `@Transaction` + `Mutex`). Category counts use `COUNT(n.id)` (empty = `0`). Deleting a category triggers `ON DELETE SET NULL` (notes move to *Uncategorized* with `updated_at` unchanged). Changing a note's category leaves `updated_at` unchanged. | `ADR-003`, `ADR-004`, `DB-02`–`DB-05` |
| **F7** | **Dark and light themes** | Users can switch theme (`LIGHT` / `DARK` / `SYSTEM`) via UI control. Colors use Material 3 Light/Dark `ColorScheme` tokens (no unreadable text or hardcoded hex clashes). Choice persists in singleton Preferences DataStore `1.3.0` across restarts and recovers gracefully from `IOException`/corruption. | `ADR-002`, `SEC-02` |
| **F8** | **Automatically save changes** | Edits debounce (~400–600ms) and flush with `NonCancellable` on `onPause`/`onStop`/Back press. `SaveStatusBadge` accurately reflects `Saving…` / `Saved` / `Save failed`. Draft survives rotation and process death mid-debounce via `SavedStateHandle`. If `UPDATE` returns `0` rows (stale editor), app does NOT re-insert, shows Snackbar `"This note was deleted"`, and navigates back to `home`. | `ADR-010`, `DB-08`–`DB-10` |
| **F9** | **Display creation and modification dates** | Editor footer displays both **Created** and **Modified** timestamps formatted in device locale from stored UTC epoch ms. `created_at` is immutable after insert. `updated_at` changes **only** on `title`/`body` edits. | `ADR-003`, `DB-05` |
| **F10** | **Persist notes after restarting** | Notes, pin states, categories, category assignments, timestamps, and theme selection all survive full app process kill and cold relaunch. App requests zero `INTERNET` or storage permissions. | `ADR-005`, `ADR-006`, `DB-01`, `DB-12` |

---

## 2. Test Execution Matrix

### 2.1 Functional & UI Tests (`FT-01`–`FT-10`)
- **`FT-01` Create & Blank Discard:** Verify non-blank title-only, body-only, and title+body notes persist; verify whitespace-only/empty new note inserts 0 rows.
- **`FT-02` Edit & No-Op Dirty Check:** Edit title/body, verify single row & bumped `updated_at`; open note, press Back without editing, verify `updated_at` unchanged.
- **`FT-03` Delete Confirmation Flow:** Tap Delete → Cancel (note remains); tap Delete → Confirm (note removed from DB & UI, no crash).
- **`FT-04` Search + Filter Combination:** Test search alone, category chip alone, search + category chip together, clear (`×`) button, and empty-results state.
- **`FT-05` Pin/Unpin Ordering:** Pin older note → appears above newer unpinned notes in *Pinned* section; unpin → returns to chronological spot in *Others*; `updated_at` unchanged.
- **`FT-06` Category CRUD & Reassignment:** Create category, verify chip & count `0`, assign 2 notes (count `2`), rename category, delete category with confirmation → notes move to *Uncategorized* with `updated_at` unchanged.
- **`FT-07` Theme Switching & Persistence:** Switch Light → Dark → System, verify contrast on Home/Editor/Categories/Dialogs, force-stop & relaunch, verify selected theme persists.
- **`FT-08` Auto-Save Status & Lifecycle Flush:** Type in editor → observe `Saving…` → `Saved`; immediately background app (`onPause`) before debounce completes → kill/relaunch → verify latest text saved.
- **`FT-09` Timestamps Display:** Verify Created and Modified dates display accurately, reflect locale, and follow `updated_at` matrix (`DATABASE_SPEC.md` §4).
- **`FT-10` Cold Restart Persistence:** Create/edit/pin/categorize notes + set Dark theme → force-stop app → relaunch → verify exact state restored.

### 2.2 Database, Schema & Concurrency Tests (`DB-01`–`DB-12`)
Full definitions tracked in [DATABASE_SPEC.md](./DATABASE_SPEC.md#8-required-automated-test-matrix-dao-schema--concurrency):
- `DB-01` Schema `1.json` verification (tables, exact index names, `NOCASE`, `SET_NULL` FK)
- `DB-02` FK `ON DELETE SET NULL` preserves `updated_at`
- `DB-03` `LEFT JOIN` + `COUNT(n.id)` returns `0` for empty categories
- `DB-04` ASCII + Unicode duplicate category rejection (including concurrent writes)
- `DB-05` `updated_at` consistency matrix across all write operations
- `DB-06` Escaped `LIKE` search (`%`, `_`, `\`) + category filter combinations
- `DB-07` UTF-8 byte validation (`title` ≤ 1 KB, `body` ≤ 512 KB, `category.name` ≤ 50 chars / 200 B)
- `DB-08` Zero-row `UPDATE` stale-editor handling (no re-insert, Snackbar + navigate home)
- `DB-09` Delete during debounce window leaves `0` rows
- `DB-10` Delete mid-initial-`INSERT` awaits ID and deletes immediately (zero orphans)
- `DB-11` Tombstone bounds (`max 256`), TTL (`30 min`), numeric-ID-only
- `DB-12` Backup rules config excludes `bh_notes.db`, `-wal`, `-shm`, DataStore `settings`

### 2.3 Edge Cases, Accessibility & Stability (`EC-01`–`EC-06`)
- **`EC-01` Keyboard & Insets:** Long note body scrolled to bottom with soft keyboard open — verify `imePadding()` / `navigationBarsPadding()` keeps cursor and footer reachable.
- **`EC-02` Long Text & Emoji Overflow:** Very long title, category name, and multi-byte emoji body — verify ellipsis on cards/chips, accurate UTF-8 byte validation, and no `CursorWindow` crash.
- **`EC-03` Rotation & Process Death:** Rotate screen mid-edit and simulate process death mid-debounce — verify draft restoration via `SavedStateHandle`.
- **`EC-04` Accessibility & Font Scaling:** Test at large system font scale (e.g., 1.5×–2.0×), verify `>= 48dp` touch targets, `contentDescription` on icon buttons, no clipped cards.
- **`EC-05` DataStore Recovery:** Verify fallback to `emptyPreferences()` on simulated `IOException`/corrupt file (no startup crash).
- **`EC-06` Rapid Interactions:** Rapid pin toggles, rapid search typing, tapping Delete immediately after typing, double-tapping Save/Delete/Create.

### 2.4 Runtime Security Verification Plan (`SEC-01`–`SEC-03`, `SEC-RT-01`–`SEC-RT-04`)
*(All runtime security checks are currently **`UNTESTED`** — static review completed under `#23`, hardening applied under `#25`; runtime execution blocked pending `ADR-011` APK build.)*

| Check ID | Area | Procedure (Post-Build on Device/Emulator) | Expected Pass Result | Status |
|---|---|---|---|---|
| **`SEC-01`** | Manifest, Permissions & Exports | Run `aapt dump permissions <apk>` / `adb shell dumpsys package com.bhnotes.app` | Zero `INTERNET` or external storage permissions; only launcher `MainActivity` is exported; `allowBackup="false"`; `FLAG_SECURE` not set. | `UNTESTED` |
| **`SEC-02`** | Sensitive-Data Logcat Exposure | Clear Logcat (`adb logcat -c`), create/edit/search/delete notes containing unique canary strings (e.g., `BH_CANARY_TITLE_99`, `BH_CANARY_BODY_99`, `BH_CANARY_CAT_99`, `BH_CANARY_QUERY_99`), trigger validation & duplicate-category errors, then grep Logcat for all canary strings. | **Zero** occurrences of note titles, bodies, category names, or search queries in Logcat. | `UNTESTED` |
| **`SEC-03`** | Release Build & R8 Config | Build release APK (or inspect merged manifest + R8 mapping), launch release build, run smoke CRUD. | `debuggable=false`, `isMinifyEnabled=true`, `isShrinkResources=true`, `fallbackToDestructiveMigration()` absent, `Log.v`/`d`/`i` stripped per `proguard-rules.pro`, Room/DataStore models intact with zero crashes. | `UNTESTED` |
| **`SEC-RT-01`** | Backup & Device-Transfer Exclusions (`SEC-L1`) | Run `adb shell bmgr backupnow com.bhnotes.app` / inspect `dumpsys package` backup flags & verify `data_extraction_rules.xml` (API 31+) and `backup_rules.xml` (API 24–30). | Backup refused (`allowBackup="false"`). Rules exclude `bh_notes.db`, `-wal`, `-shm`, `-journal`, and `datastore/settings.preferences_pb` / `datastore/`. | `UNTESTED` |
| **`SEC-RT-02`** | DB & DataStore Persistence & Recovery | Create notes, categories, pin state, and Dark theme → `adb shell am force-stop com.bhnotes.app` → cold relaunch. Separately simulate corrupt/unreadable DataStore file and relaunch. | All data & theme persist across restart. Corrupt DataStore triggers `ReplaceFileCorruptionHandler` fallback with zero crash and without touching `bh_notes.db`. | `UNTESTED` |
| **`SEC-RT-03`** | Error Handling & Input Boundary Safety | Trigger blank category, >50-char category, Unicode duplicate (`Café`/`café`), oversized UTF-8 emoji body (>512 KB), and `LIKE` wildcards (`%`, `_`, `\`). | Typed user-friendly error messages shown; zero unhandled exceptions, zero `CursorWindow` crashes, zero SQL stack traces leaked to UI. | `UNTESTED` |
| **`SEC-RT-04`** | Tombstone Hygiene & Stale-Editor Safety | Delete note externally while open in editor and trigger save/pin/category change; confirm `TombstoneStore` stores numeric IDs only (max `256` / `30 min` TTL). | Shows `"This note was deleted"`, navigates back to `home`, zero row resurrection, no deleted note content retained in memory/tombstones. | `UNTESTED` |

---

## 3. Test Layers, Tooling & Environment Status

| Layer | Target Tooling | Automated Suite File | Covers | Current Status |
|---|---|---|---|---|
| **Unit Tests (JVM)** | JUnit + Coroutines Test + Fake clock/repo | [RepositoryLogicTest.kt](../app/src/test/java/com/bhnotes/app/data/RepositoryLogicTest.kt) | `DB-04` (repo), `DB-05`, `DB-06`, `DB-07`, `DB-08`, `DB-09`, `DB-11` | `WRITTEN — UNTESTED` (awaiting `ADR-011`) |
| **ViewModel Integration (JVM)** | JUnit + Coroutines Test + `SavedStateHandle` | [ViewModelIntegrationTest.kt](../app/src/test/java/com/bhnotes/app/ui/ViewModelIntegrationTest.kt) | `FT-01`–`FT-08`, `DB-08`, `DB-09` (debounce, flush, delete-during-debounce, filter reset, pin order, dup category, theme) | `WRITTEN — UNTESTED` (awaiting `ADR-011`) |
| **Database / Integration** | Room in-memory DB + `MigrationTestHelper` (`1.json`) | [BhNotesDatabaseTest.kt](../app/src/androidTest/java/com/bhnotes/app/data/local/db/BhNotesDatabaseTest.kt) | `DB-01`–`DB-06`, `DB-08` (DAO layer) | `WRITTEN — UNTESTED` (awaiting `ADR-011`) |
| **Compose UI Tests** | Compose UI Test (`createComposeRule`) | [BhNotesUiTest.kt](../app/src/androidTest/java/com/bhnotes/app/ui/BhNotesUiTest.kt) | Empty states, search/clear, delete dialog cancel, pinned header, category dup/delete notice, Light/Dark themes, editor back nav | `WRITTEN — UNTESTED` (awaiting `ADR-011`; add `NavHost` E2E after `C1` fix) |
| **Static / Security Config** | Manifest, XML, ProGuard & CI inspection | `docs/SECURITY_REVIEW_P7.md` | `DB-12`, `SEC-M1`/`M2`, `SEC-L1`–`L4` | `STATIC REVIEW DONE — HARDENED` (`#23`/`#25`; re-verify pending) |
| **Runtime Security Checks** | `adb`, Logcat, backup/release APK inspection | §2.4 (`SEC-01`–`03`, `SEC-RT-01`–`04`) | Permissions, canary Logcat, backup exclusions, R8, persistence, error handling | `UNTESTED — BLOCKED` (`ADR-011`) |
| **APK Build & Device E2E** | Gradle APK + `adb` install/smoke test | — | `FT-10`, cold restart, real IME, Logcat (`SEC-02`) | `BLOCKED` (`ADR-011`: no JDK/Gradle/SDK/`aapt2` on Termux host) |

### Post-Fix Regression Targets (From Phase 6 `#19` / `#20`)
Re-verify after `@FrontendDeveloper` patches `C1`, `M1`–`M5`, and `CA-01`–`CA-06`:
- `C1`: `BhNotesNavHost` compiles cleanly with `NoteEditorUiState.NEW_NOTE_ID`.
- `M1`/`CA-01`: Unsaved draft restores properly after process death mid-debounce (`KEY_LAST_PERSISTED_REVISION`).
- `M2`: Failed quick-create category in `CategoryPickerSheet` preserves typed input.
- `M3`/`CA-02`/`CA-03`: Pin/category changes mid-`CREATING` sync after `createNote()` returns `newId`; failed category update rolls back.
- `M4`: Single `imePadding()` + balanced `Created`/`Updated` footer layout.
- `M5`: Double-tapping Back pops only once.

---

## 4. Defect & Release Gate Criteria
- **Zero Critical/High open bugs** (especially data loss, resurrection of deleted notes, crashes, backup/permission leaks).
- **100% of `FT-01`–`FT-10`, `DB-01`–`DB-12`, and `SEC-01`–`SEC-03` executed with recorded evidence** before approving release.
- Any test blocked by `ADR-011` (local APK compilation/device run) will be explicitly reported as **`BLOCKED`**, never marked passed or assumed working.
- Bug reports will follow the standard DevForce QA format (Title, Severity, Component, Repro Steps, Expected vs. Actual, Environment, Suggested Fix).
