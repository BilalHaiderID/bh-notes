# BH Notes — Phase 6 Contract & Race Audit (`#20`)

- **Task:** `#20` (Phase 6 — Contract & Race Audit)
- **Owner:** BackendDeveloper
- **Status:** `COMPLETED — FIXES REQUIRED BEFORE BUILD` (Static audit only; uncompiled/untested pending `ADR-011`)
- **Scope:** `AppContainer.kt`, `NoteDao.kt`, `CategoryDao.kt`, `NotesRepository.kt`, `CategoryRepository.kt`, `ThemeRepository.kt`, `TombstoneStore.kt`, `HomeViewModel.kt`, `NoteEditorViewModel.kt`, `CategoryViewModel.kt`, `BhNotesNavHost.kt`

---

## 1. Repository / DAO / DI Contract Matrix

| Seam | Status | Notes |
|---|---|---|
| `AppContainer` ↔ `BhNotesDatabase` / DAOs / Repos / Prefs | **MATCH** | All constructor params and lazy bindings match exact types and signatures. |
| `NotesRepositoryImpl` ↔ `NoteDao` | **MATCH** | Uses `insertNote` (`ABORT`), `updateNoteContent`, `updateNoteCategory`, `updateNotePin`, `deleteNoteById`, `getNoteById`, `observeNoteById`, `observeNotes`. Zero `REPLACE`. |
| `CategoryRepositoryImpl` ↔ `CategoryDao` | **MATCH** | Uses `observeCategoriesWithCount` (`COUNT(n.id)`), `insertCategoryIfUnique`, `renameCategoryIfUnique`, `deleteCategoryById`. |
| `ThemeRepositoryImpl` ↔ `ThemePreferences` | **MATCH** | Singleton `settings` DataStore with `IOException` fallback and `ReplaceFileCorruptionHandler`. |
| `BhNotesNavHost` ↔ `NoteEditorViewModel` | **BROKEN (Compile Error)** | References `NoteEditorViewModel.NEW_NOTE_ID` (`BhNotesNavHost.kt:28, 76`), but constant lives on `NoteEditorUiState.Companion.NEW_NOTE_ID`. *(Matches CodeReviewer `C1`.)* |

---

## 2. Autosave, Delete & Concurrency Race Audit

| ID | Severity | Location | Finding & Required Fix |
|---|---|---|---|
| **`CA-01`** | **Major** | `NoteEditorViewModel.kt:83–90, 154–178` | `lastPersistedRevision` is initialized equal to `revision` for existing notes, breaking unsaved-draft restore after process death mid-debounce. **Fix:** Persist `KEY_LAST_PERSISTED_REVISION` in `SavedStateHandle` and update it after every successful create/update. *(Matches CodeReviewer `M1`.)* |
| **`CA-02`** | **Major** | `NoteEditorViewModel.kt:295–297, 388–408` | **Mid-`CREATING` race:** If the user selects a category or toggles pin *while* initial `createNote()` is in flight (`noteId == -1L`), the repo update is skipped because `currentNoteId == NEW_NOTE_ID`. After `createNote()` returns `newId`, `persistCurrentDraft()` checks `snapshot.isPinned` (ignoring the result) and **does not check whether `_uiState.value.categoryId != snapshot.categoryId`**. **Fix:** After `createNote()` succeeds, compare live `_uiState.value.isPinned` and `_uiState.value.categoryId` against `snapshot` and run any needed delta updates, surfacing errors. |
| **`CA-03`** | **Major** | `NoteEditorViewModel.kt:388–408` | `onSelectCategory()` updates `_uiState` and `savedStateHandle` optimistically, but on non-`NoteNotFound` failure it only emits a Snackbar and **never rolls back** `categoryId`. **Fix:** Capture `previousCategoryId` before updating and roll back both `_uiState` and `savedStateHandle` on failure. *(Matches CodeReviewer `M3`.)* |
| **`CA-04`** | **Minor** | `NoteEditorViewModel.kt:122–134` | When a category is deleted externally, `observeCategories()` clears `categoryId` in `_uiState` to `null` (good), **but does not clear `savedStateHandle[KEY_CATEGORY_ID]`**. **Fix:** Also set `savedStateHandle[KEY_CATEGORY_ID] = -1L` when pruning a deleted category. |
| **`CA-05`** | **Minor** | `NoteEditorViewModel.kt:183–199` | `startObservingMetadata()` ignores `note == null`. If an open `SAVED` note is deleted externally before the user edits, the editor stays open until the next write fails. **Fix:** Trigger `handleDeletedExternally()` if `note == null` while `lifecycleState == EditorLifecycleState.SAVED`. |
| **`CA-06`** | **Minor** | `CategoryViewModel.kt:79–98` | While `createCategory`/`renameCategory` is in flight, `editorDialog.value = current.copy(errorMessage = ...)` can overwrite newer keystrokes in `nameInput`. **Fix:** Update `errorMessage` using the latest `editorDialog.value?.copy(errorMessage = ...)` instead of the stale `current` snapshot. |

---

## 3. `NoteNotFound`, Tombstone & State Synchronization Verification

- **`0`-row `UPDATE` safety:** **PASS** — `NotesRepositoryImpl` checks `rowsUpdated == 0` in `updateNoteContent`, `updateNoteCategory`, and `updateNotePin`, never falls back to `@Insert`, marks the numeric ID in `TombstoneStore`, and returns `AppError.Domain.NoteNotFound`.
- **Tombstone hygiene:** **PASS** — `TombstoneStore` stores `Long` IDs only (max `256`, `30 min` TTL, `Mutex`-protected).
- **Delete vs. autosave serialization:** **PASS** — Both `NoteEditorViewModel` (`saveMutex`) and `NotesRepositoryImpl` (per-note `Mutex` + `NonCancellable` delete) serialize writes and cancel `debounceJob` before delete.
- **`updated_at` invariance (`ADR-003`):** **PASS** — Dirty-check skips unchanged `title`/`body`; `updateNotePin` and `updateNoteCategory` use separate SQL statements that never touch `updated_at`.
- **`HomeViewModel` sync:** **PASS** — Automatically resets `selectedFilter` to `NoteFilter.All` if the active category is deleted; handles both `deleteNote` outcomes (`true`/`false`) cleanly; surfaces `AppResult.Failure` messages via Snackbar.
- **No sensitive logging:** **PASS** — Zero `Log.*` calls containing note content, titles, category names, or search queries.

---

## 4. Recommended Patch Order (for `@FrontendDeveloper`)
1. `BhNotesNavHost.kt` (`C1` — `NEW_NOTE_ID` import/reference)
2. `NoteEditorViewModel.kt` (`CA-01`, `CA-02`, `CA-03`, `CA-04`, `CA-05`, plus CodeReviewer `M5` `isClosing` guard)
3. `CategoryViewModel.kt` (`CA-06`)
4. `CategoryPickerSheet.kt` & `NoteEditorScreen.kt` (CodeReviewer `M2`, `M4`)
