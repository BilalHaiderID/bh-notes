# BH Notes — Technical Architecture Document (v1.0)

- **Task:** `#14` (Phase 2 — Technical Architecture)
- **Status:** `COMPLETED` (Approved by SoftwareArchitect under DevForce autonomous authority)
- **Owner:** SoftwareArchitect
- **Platform:** Native Android Application (`APK`, `minSdk = 24`)
- **References:** [REQUIREMENTS_SRS.md](./REQUIREMENTS_SRS.md) · [DATABASE_SPEC.md](./DATABASE_SPEC.md) · [DECISIONS.md](./DECISIONS.md) (`ADR-001`–`ADR-011`) · [IMPLEMENTATION_PLAN.md](./IMPLEMENTATION_PLAN.md) · [TEST_PLAN.md](./TEST_PLAN.md)

---

## 1. Architectural Overview & Goals

**BH Notes** is an **offline-first, single-module (`:app`) Native Android** application built with **Kotlin, Jetpack Compose (Material 3), Room (SQLite), Preferences DataStore, and MVVM**.

### Core Design Goals
1. **Simple & maintainable:** Zero backend, zero unnecessary frameworks, minimal boilerplate.
2. **Low build & RAM footprint:** Single `:app` module, manual DI (`AppContainer`), KSP for Room only (`ADR-001`, `ADR-002`).
3. **Data-loss resistant:** Race-safe autosave, explicit `@Insert`/`UPDATE`, bounded numeric-ID tombstones, `ON DELETE SET NULL`, no destructive migrations (`ADR-004`, `ADR-010`).
4. **Privacy & least privilege:** Zero `INTERNET` or storage permissions, `allowBackup="false"`, zero content logging (`ADR-005`, `ADR-006`).

---

## 2. Layered Architecture & Data Flow (UDF MVVM)

```mermaid
flowchart TD
    UI["Jetpack Compose UI (Screens & Components)"] -->|User Intents / Events| VM["ViewModels (StateFlow + One-Shot Events)"]
    VM -->|Immutable UiState| UI
    VM -->|Suspend calls & Flow| REPO["Repositories (Notes, Categories, ThemePrefs)"]
    REPO -->|Validation & Mutex / Tombstone| DATA["Local Data Sources"]
    DATA --> ROOM["Room 2.8.5 (SQLite WAL: bh_notes.db)"]
    DATA --> DS["Preferences DataStore 1.3.0 (settings)"]
```

### Layer Responsibilities
- **UI Layer (`ui/`):** Stateless Composables consuming immutable `UiState` via `collectAsStateWithLifecycle()`. Applies edge-to-edge system insets (`imePadding()`, `navigationBarsPadding()`). Contains zero database or business logic.
- **Presentation Layer (`ui/screens/*/*ViewModel.kt`):** Manages screen state, input debouncing (search ~200–250 ms, autosave ~400–600 ms), `SavedStateHandle` draft recovery, and one-shot UI events (Snackbar, navigation back, confirm delete).
- **Domain / Models (`model/`):** Pure Kotlin immutable models (`Note`, `Category`, `CategoryWithCount`, `ThemeMode`, `NoteFilter`, `SaveStatus`, typed validation/domain error sealed types). No heavy Clean Architecture use-case layer in MVP.
- **Data / Repository Layer (`data/repository/`):** Enforces UTF-8 byte validation (`ADR-009`), injectable `Clock` timestamps, `updated_at` content-only rule (`ADR-003`), per-note `Mutex` + editor state machine, bounded tombstone store (`ADR-010`), transactional Unicode-safe category checks, and SQLite `LIKE` wildcard escaping (`ADR-007`).
- **Local Persistence (`data/local/`):**
  - `db/`: Room `2.8.5` database (`bh_notes.db`), `NoteEntity`, `CategoryEntity`, `NoteDao`, `CategoryDao`, exported schema `1.json`.
  - `prefs/`: Singleton `preferencesDataStore(name = "settings")` with `IOException` fallback and `ReplaceFileCorruptionHandler`.
- **Dependency Injection (`di/AppContainer.kt`):** Manual container held by `BHNotesApp : Application`. Provides singletons for DB, DAOs, DataStore, `TombstoneStore`, `Clock`, and repositories, plus `ViewModelProvider.Factory` helpers.

---

## 3. Technology Stack & Trade-Offs (`ADR-002`)

| Component | Version / Choice | Rationale | Trade-Off |
|---|---|---|---|
| **Language** | Kotlin `2.3.20` | Official Android standard, coroutines/Flow | Requires matching KSP |
| **Annotation Processor** | KSP `2.3.15+` (Room only) | Faster, lower RAM than KAPT | None significant |
| **Build Plugin** | AGP `8.13.x` (Gradle `8.13+`, JDK `17+`) | Stable baseline avoiding AGP 9 built-in Kotlin churn | Not bleeding-edge AGP 9 |
| **UI Toolkit** | Jetpack Compose BOM `2026.12.00` (Material 3) | Declarative UI, aligned artifact versions | Compose compiler adds modest build overhead |
| **Navigation** | Navigation Compose `2.10.2` | Single-activity `NavHost` | Simple string/route args for MVP |
| **Lifecycle** | Lifecycle / ViewModel Compose `2.11.1` | `collectAsStateWithLifecycle()`, `SavedStateHandle` | — |
| **Database** | Room `2.8.5` (`androidx.room`, WAL) | Mature API, full docs, avoids `room3` package churn | Not `3.0.3` |
| **Preferences** | DataStore Preferences `1.3.0` | Async, Flow-native, corruption-safe | Slightly heavier than SharedPreferences |
| **DI** | Manual `AppContainer` | Zero codegen, minimal RAM/build time | Minor factory boilerplate |
| **Search** | Escaped SQLite `LIKE ... ESCAPE '\'` | Zero sync/virtual-table complexity | Full table scan at huge scale (FTS4 deferred to `Migration(1, 2)`) |
| **Encryption** | OS Sandbox + Device FBE (no SQLCipher) | Small APK, no native `aarch64` build pain or key-loss risk | Not hardened against rooted devices |

---

## 4. Package Structure (`com.bhnotes.app`)

```text
app/src/main/java/com/bhnotes/app/
├── BHNotesApp.kt                  # Application subclass holding AppContainer
├── MainActivity.kt                # Edge-to-edge host, theme observer, NavHost
├── di/
│   └── AppContainer.kt            # Manual DI graph & ViewModel factories
├── model/
│   ├── Note.kt                    # Domain model
│   ├── Category.kt                # Category & CategoryWithCount
│   ├── ThemeMode.kt               # LIGHT, DARK, SYSTEM
│   ├── SaveStatus.kt              # Idle, Saving, Saved, Error
│   ├── NoteFilter.kt              # All, Uncategorized, ByCategory(id)
│   └── AppError.kt                # ValidationError & DomainError sealed types
├── data/
│   ├── local/
│   │   ├── db/
│   │   │   ├── BhNotesDatabase.kt # RoomDatabase v1, exportSchema = true
│   │   │   ├── CategoryEntity.kt  # @ColumnInfo(NOCASE), explicit unique index
│   │   │   ├── NoteEntity.kt      # SET_NULL FK, explicit composite indexes
│   │   │   ├── CategoryDao.kt     # COUNT(n.id), @Transaction CRUD
│   │   │   └── NoteDao.kt         # Explicit Insert/Update/Delete, escaped LIKE
│   │   └── prefs/
│   │       └── ThemePreferences.kt # Singleton DataStore("settings") + recovery
│   ├── util/
│   │   ├── Clock.kt               # Injectable time source (UTC epoch ms)
│   │   ├── TextValidators.kt      # UTF-8 byte caps (ADR-009)
│   │   ├── SqlEscaper.kt          # LIKE wildcard escaping (\, %, _)
│   │   └── TombstoneStore.kt      # Bounded LinkedHashMap (max 256, 30 min TTL)
│   └── repository/
│       ├── NotesRepository.kt     # Interface + Impl (Mutex, state machine)
│       ├── CategoryRepository.kt  # Interface + Impl (Mutex + @Transaction)
│       └── ThemeRepository.kt     # Interface + Impl (DataStore Flow)
└── ui/
    ├── navigation/
    │   └── BhNotesNavHost.kt      # home, editor?noteId={noteId}, categories
    ├── theme/
    │   ├── Color.kt
    │   ├── Type.kt
    │   └── Theme.kt               # Material 3 Light/Dark schemes
    ├── components/
    │   ├── NoteCard.kt
    │   ├── SearchInputBar.kt
    │   ├── CategoryChipRow.kt
    │   ├── SaveStatusBadge.kt
    │   ├── EmptyStateView.kt
    │   ├── ConfirmDeleteDialog.kt
    │   └── CategoryPickerSheet.kt
    └── screens/
        ├── home/
        │   ├── NotesListScreen.kt
        │   └── HomeViewModel.kt
        ├── editor/
        │   ├── NoteEditorScreen.kt
        │   └── EditorViewModel.kt
        └── categories/
            ├── CategoryManageScreen.kt
            └── CategoriesViewModel.kt
```

---

## 5. Navigation & Screen Contracts

| Route | Screen | Key Inputs / Outputs |
|---|---|---|
| `home` | `NotesListScreen` | Start destination. Observes combined `(NoteFilter, debouncedQuery)` stream. `FAB` navigates to `editor?noteId=-1`. |
| `editor?noteId={noteId}` | `NoteEditorScreen` | `noteId = -1L` for new note. Handles `SavedStateHandle` draft restore, debounced autosave, `NonCancellable` flush on `onPause`/`onStop`/Back, pin/category toggles, delete confirmation, and stale-editor Snackbar + pop back. |
| `categories` | `CategoryManageScreen` | Lists categories with live `COUNT(n.id)`. Add/Rename modal with inline Unicode-safe duplicate errors; Delete confirmation warns notes move to *Uncategorized*. |

---

## 6. Concurrency, State Machine & Data Integrity Flows

### 6.1 Editor Auto-Save & Delete Lifecycle (`ADR-003`, `ADR-010`)
```text
NEW_UNSAVED ──(non-blank save)──► CREATING ──(insert returns id)──► SAVED(id)
     │                               │                                 │
     └──(confirm delete / blank)     └──(delete awaits id, deletes)    └──(confirm delete / 0-row UPDATE)
                                                                              │
                                                                              ▼
                                                                    DELETING ──► DELETED (+ tombstone)
```
- **Single writer per note:** Per-note `Mutex` serializes `insert`, `update`, and `delete`.
- **No `REPLACE`:** Content edits run targeted `UPDATE notes SET title=:t, body=:b, updated_at=:u WHERE id=:id`. Returning `0` rows transitions to `DELETED`, adds numeric `noteId` to `TombstoneStore` (max `256`, TTL `30 min`), shows Snackbar `"This note was deleted"`, and pops back.
- **`updated_at` invariance (`ADR-003`):** Separate DAO queries for `is_pinned` and `category_id`; neither touches `updated_at`.
- **UTF-8 byte guard (`ADR-009`):** `title <= 1,024 B`, `body <= 524,288 B`, `category.name <= 50 chars / 200 B` validated before Room calls.

### 6.2 Search & Filter Pipeline (`ADR-007`)
`queryFlow.debounce(250ms).map { trim + escapeLike }` combined with `categoryFilterFlow` → `flatMapLatest` into Room `Flow` ordered `is_pinned DESC, updated_at DESC`.

### 6.3 Theme Pipeline
`MainActivity` collects `themeRepository.themeMode` (`LIGHT` / `DARK` / `SYSTEM`) via `collectAsStateWithLifecycle()` and passes it to `BHNotesTheme`.

---

## 7. Security, Backup & Build Architecture

- **Manifest & Backup (`ADR-005`):**
  - Zero `INTERNET` or storage permissions.
  - `android:exported="false"` on all components except launcher `MainActivity`.
  - `android:allowBackup="false"` + `data_extraction_rules.xml` (API 31+) & `backup_rules.xml` (API 24–30) excluding `bh_notes.db`, `-wal`, `-shm`, and DataStore `settings`.
- **Logging:** Never log note titles, bodies, category names, or search queries (error class/code only).
- **Release Config:** `debuggable = false`, R8 minification enabled, **never** call `fallbackToDestructiveMigration()`.
- **Build Paths (`ADR-011`):**
  - **Path A (Recommended):** GitHub Actions / external `x86_64` CI or Android Studio (`.github/workflows/android-build.yml`).
  - **Path B (Fallback, needs approval to install tools):** Termux `aarch64` with native `aapt2` override, `org.gradle.jvmargs=-Xmx1024m -XX:+UseG1GC`, `org.gradle.parallel=false`, `kotlin.compiler.execution.strategy=in-process`, `--no-daemon --max-workers=1`.

---

## 8. Extension Points (Post-MVP)
- **Full-Text Search:** Add FTS4 virtual table via `Migration(1, 2)` with `MigrationTestHelper` verified against `1.json`.
- **Encrypted Storage:** Swap Room `SupportFactory` for SQLCipher + Keystore if sensitive-notes scope is introduced.
- **Export / Backup:** Checkpoint WAL before exporting JSON/ZIP, clear `TombstoneStore` on restore.
- **DI Scaling:** Replace `AppContainer` with Hilt only if module/screen count grows substantially.

---

## 9. Architectural Risks & Mitigations

| Risk | Severity | Mitigation |
|---|---|---|
| Local Termux toolchain missing / OOM (`ADR-011`) | High | Standard Gradle + CI workflow (Path A); capped heap fallback (Path B) |
| Autosave/delete race resurrecting notes | High | Per-note `Mutex`, explicit `UPDATE`, cancel debounce, bounded tombstone (`ADR-010`) |
| Process death mid-debounce | Medium | `SavedStateHandle` draft + `NonCancellable` flush on `onPause`/`onStop`/Back |
| Unicode category dup race | Medium | Repository `Mutex` + Room `@Transaction` + `LOWER()`/NFC check |
| Multi-byte `CursorWindow` (~2 MB) crash | Medium | UTF-8 byte-size validation (`ADR-009`) |
| Mid-write WAL backup corruption | Medium | `allowBackup="false"` + explicit exclusion XMLs (`ADR-005`) |
| Keyboard hiding editor/dates | Low | `imePadding()` + `navigationBarsPadding()` + scrollable editor |
