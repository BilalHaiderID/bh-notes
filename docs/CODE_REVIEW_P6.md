# BH Notes — Phase 6 Independent Code Review Report (Task #19)

**Reviewer:** CodeReviewer  
**Scope:** All 19 UI files under `app/src/main/java/com/bhnotes/app/ui/` (plus cross-checks against `MainActivity.kt` and `NotesRepository.kt`)  
**Build/Test Status:** Static source inspection only — **uncompiled / untested** locally (`ADR-011`: JDK 17+, Gradle, Kotlin compiler, Android SDK, and `aapt2` are missing on host Termux `aarch64`).  
**Overall Status:** **`CHANGES REQUESTED`** (1 compile blocker + 5 major logic/UX bugs identified)

---

## 1. Files Reviewed (19 / 19 UI Files)

| Area | File | Result |
|---|---|---|
| Theme | `ui/theme/Color.kt` | Pass |
| Theme | `ui/theme/Type.kt` | Pass |
| Theme | `ui/theme/Theme.kt` | Pass |
| Util | `ui/util/DateFormatters.kt` | Minor suggestion |
| Component | `ui/components/NoteCard.kt` | Minor suggestion (a11y) |
| Component | `ui/components/SearchInputBar.kt` | Pass |
| Component | `ui/components/CategoryChipRow.kt` | Pass |
| Component | `ui/components/SaveStatusBadge.kt` | Pass |
| Component | `ui/components/EmptyStateView.kt` | Pass |
| Component | `ui/components/ConfirmDeleteDialog.kt` | Pass |
| Component | `ui/components/CategoryPickerSheet.kt` | **Major issue** |
| Component | `ui/components/ThemePickerDialog.kt` | Pass |
| Home | `ui/screens/home/HomeViewModel.kt` | Minor suggestion |
| Home | `ui/screens/home/NotesListScreen.kt` | Pass |
| Editor | `ui/screens/editor/NoteEditorViewModel.kt` | **Major issues (×3)** |
| Editor | `ui/screens/editor/NoteEditorScreen.kt` | **Major issue** |
| Categories | `ui/screens/categories/CategoryViewModel.kt` | Pass |
| Categories | `ui/screens/categories/CategoryManageScreen.kt` | Pass |
| Navigation | `ui/navigation/BhNotesNavHost.kt` | **Critical compile blocker** |

Cross-checked contracts: `MainActivity.kt`, `data/repository/NotesRepository.kt`.

---

## 2. Critical Issues (Must Fix Before Build)

### C1. Unresolved reference: `NoteEditorViewModel.NEW_NOTE_ID`
- **File:** `ui/navigation/BhNotesNavHost.kt` (lines **28**, **76**)
- **Evidence:** Both `BhNotesRoutes.editorRoute()` and `navArgument`'s `defaultValue` reference `NoteEditorViewModel.NEW_NOTE_ID`, which does not exist. The constant is defined on `NoteEditorUiState.Companion.NEW_NOTE_ID` (`NoteEditorViewModel.kt:67`).
- **Impact:** Guaranteed Kotlin compilation error.
- **Exact Fix:** Import `NoteEditorUiState` and replace `NoteEditorViewModel.NEW_NOTE_ID` with `NoteEditorUiState.NEW_NOTE_ID` on lines 28 and 76 (or add `const val NEW_NOTE_ID = NoteEditorUiState.NEW_NOTE_ID` on `NoteEditorViewModel.Companion`).

---

## 3. Major Issues (Logic, Race & UX Correctness)

### M1. Process-death unsaved-draft restore is broken for existing notes
- **File:** `ui/screens/editor/NoteEditorViewModel.kt` (lines **83–90**, **155–169**)
- **Evidence:**
  ```kotlin
  private var lastPersistedRevision: Long = if (
      (savedStateHandle.get<Long>(KEY_NOTE_ID) ?: NoteEditorUiState.NEW_NOTE_ID) != NoteEditorUiState.NEW_NOTE_ID
  ) {
      revision
  } else {
      0L
  }
  ```
- **Impact:** When an existing note is killed mid-debounce and restored, `lastPersistedRevision` equals the restored `revision`. Consequently, `revision > lastPersistedRevision` is always `false`, silently discarding the user's unsaved title/body edits. In addition, lines 166–175 unconditionally overwrite `categoryId` and `isPinned` from DB even when restoring a draft.
- **Exact Fix:** Persist `KEY_LAST_PERSISTED_REVISION` in `SavedStateHandle` (updated on every successful `createNote` / `updateNoteContent`, initialized to `0L`). Only overwrite `title`, `body`, `categoryId`, and `isPinned` from DB when `revision <= lastPersistedRevision`.

### M2. `CategoryPickerSheet` wipes user input when quick-create fails validation
- **File:** `ui/components/CategoryPickerSheet.kt` (lines **120–124**)
- **Evidence:**
  ```kotlin
  onQuickCreateCategory(newCategoryName)
  if (newCategoryName.isNotBlank()) {
      newCategoryName = ""
  }
  ```
- **Impact:** Because `onQuickCreateCategory` runs asynchronously in a coroutine, clearing `newCategoryName` unconditionally erases the user's text even when validation fails (duplicate category name, >50 chars, or >200 UTF-8 bytes).
- **Exact Fix:** Hoist the quick-create input into `NoteEditorUiState` (matching `CategoryViewModel`'s dialog pattern) and clear it **only** inside `AppResult.Success`.

### M3. Missing rollback on `onSelectCategory` failure & ignored `updateNotePin` failure on initial create
- **File:** `ui/screens/editor/NoteEditorViewModel.kt` (lines **294–296**, **388–408**)
- **Evidence:**
  - Line 295: `if (snapshot.isPinned) { notesRepository.updateNotePin(newId, true) }` discards the returned `AppResult` (unlike every other repo write).
  - Lines 390–407: `onSelectCategory` optimistically updates UI state and `savedStateHandle[KEY_CATEGORY_ID]` before awaiting `notesRepository.updateNoteCategory(...)`. On a non-`NoteNotFound` failure, it emits a Snackbar but never rolls back `categoryId`.
- **Exact Fix:**
  - Capture `previousCategoryId = _uiState.value.categoryId` before updating and restore it + `savedStateHandle[KEY_CATEGORY_ID]` on non-`NoteNotFound` failure.
  - Check the `AppResult` of `updateNotePin(newId, true)` after initial create; on failure revert `isPinned` (and `KEY_IS_PINNED`) and emit `EditorEvent.ShowMessage(...)`.

### M4. Double `imePadding()` & cramped timestamp footer in `NoteEditorScreen`
- **File:** `ui/screens/editor/NoteEditorScreen.kt` (lines **153**, **164–180**, **198**)
- **Evidence:** `imePadding()` is applied to **both** the `Scaffold` `bottomBar` (line 153) and the scrollable `Column` body (line 198). Because `Scaffold`'s `innerPadding` already accounts for the `bottomBar` height, double `imePadding()` inserts extra blank vertical space above the timestamps bar when the keyboard is visible. Separately, `Created` and `Updated` timestamps share one horizontal `Row` with `maxLines = 1` where only `Created` has `Modifier.weight(1f)`.
- **Exact Fix:** Keep `imePadding()` on `bottomBar` only (apply `imePadding()` to the body only when `bottomBar` is absent). For timestamps, use a `Column` or `FlowRow` (or give both equal weight) so large system font scaling doesn't aggressively truncate `Created`.

### M5. Rapid double-tap on Back can pop twice
- **File:** `ui/screens/editor/NoteEditorViewModel.kt` (lines **244–252**) & `ui/navigation/BhNotesNavHost.kt` (lines **87–89**)
- **Evidence:** `onBackPressed()` launches a coroutine and sends `EditorEvent.NavigateBack` on every tap without guarding against duplicate navigation.
- **Exact Fix:** Guard `onBackPressed()` with an `isClosing` flag in `NoteEditorViewModel` (reset only on error if you stay open) or check `navController.currentBackStackEntry` lifecycle (`Lifecycle.State.RESUMED`) before calling `popBackStack()`.

---

## 4. Minor Suggestions

1. **`NoteCard.kt` (lines 67–76 vs 91–106) — TalkBack redundancy:** Pinned notes render a leading pin icon with `contentDescription = "Pinned note"` right next to an action button labeled `"Unpin note"`. Set `contentDescription = null` on the decorative leading icon so screen readers aren't noisy.
2. **`HomeViewModel.kt` (lines 72–76) — Instant clear-search refresh:** `searchQuery.debounce(220L)` delays UI refresh even when the user taps the Clear (`×`) button. Bypass debounce when `query.isEmpty()` for snappier UX.
3. **`DateFormatters.kt` (lines 12–28) — Duplication & allocations:** `formatCardDate` and `formatEditorTimestamp` are identical and allocate a new `DateFormat` on each call. Consolidate to a single helper.
4. **`NoteEditorViewModel.kt` (line 206–215) — Stale metadata observer check:** `startObservingMetadata` handles `note == null` by returning silently. Consider matching external deletion semantics consistently via `handleDeletedExternally()` when not already `DELETING`/`DELETED`, or document why it relies on `update*` returning `NoteNotFound`.

---

## 5. Architecture, Safety & Accessibility Checks

- **Zero hardcoded hex colors** in screens or components (all routed through `MaterialTheme.colorScheme`).
- **Minimum `48.dp` touch targets** respected on `NoteCard`, `CategoryRowItem`, `CategoryPickerRow`, and `ThemeOptionRow`.
- **Flexible heights (`heightIn(min = ...)`)** used on cards and list rows for font-scaling resilience.
- **Race safety (positive):** `NoteEditorViewModel` uses `saveMutex` + `EditorLifecycleState` + `NonCancellable` delete/flush, and `NotesRepositoryImpl` uses per-note `Mutex`, bounded numeric-ID-only `TombstoneStore`, dirty-check avoiding unchanged `updated_at` bumps, and zero `REPLACE`. No note content is logged anywhere in the UI layer.
- **`LazyColumn` keys (positive):** `NotesListScreen` uses distinct `"pin_${it.id}"` and `"note_${it.id}"` keys, avoiding duplicate-key crashes when pinning/unpinning moves notes across sections.

---

## 6. Testing Concerns & Missing Verification

- **No Compose UI or unit tests have been executed** (`ADR-011` toolchain missing locally).
- Ensure Phase 8 test prep (`#21`) explicitly covers:
  1. `BhNotesNavHost` compiles and launches `editor?noteId=-1` and existing `noteId`.
  2. Mid-debounce process death restores unsaved title/body/category/pin edits (regression for `M1`).
  3. Quick-create category failure preserves user text and shows inline error (regression for `M2`).
  4. Non-`NoteNotFound` failure on `onSelectCategory` rolls back UI state (regression for `M3`).
  5. Double-tapping Back only pops once (regression for `M5`).

---

## 7. Final Recommendation

*(Original review: `CHANGES REQUESTED` — resolved in Task `#24` and `#25`.)*

---

## 8. Independent Re-Verification Addendum (`#24` + `#25`)

**Re-Verification Status:** **`APPROVED`** *(static source inspection only — **uncompiled / not runtime verified** pending `ADR-011`)*

Inspected all modified files directly on disk (`8` UI files from `#24` + `6` CI/config/hardening files from `#25`):

| Finding | Status | Verified Evidence |
|---|---|---|
| `C1` (`NEW_NOTE_ID`) | **RESOLVED** | `BhNotesNavHost.kt:30, 78` now use `NoteEditorUiState.NEW_NOTE_ID`. |
| `M1` / `CA-01` (draft restore) | **RESOLVED** | `NoteEditorViewModel.kt:85–86, 152–172, 291, 361` persist `KEY_LAST_PERSISTED_REVISION` and preserve restored `categoryId`/`isPinned`. |
| `M2` (`CategoryPickerSheet`) | **RESOLVED** | `CategoryPickerSheet.kt:120–124` clears input only inside `onSuccess` callback. |
| `M3` / `CA-02` / `CA-03` (sync & rollback) | **RESOLVED** | `NoteEditorViewModel.kt:299–332, 396–415` sync post-create `isPinned`/`categoryId` deltas and roll back on non-`NoteNotFound` failure. |
| `M4` (`imePadding` & footer) | **RESOLVED** | `NoteEditorScreen.kt:94, 150, 162–176` use single `Scaffold` `imePadding()` and equal `weight(1f)` on timestamps. |
| `M5` (double-tap Back) | **RESOLVED** | `isClosing` guard (`NoteEditorViewModel.kt:248`) + `Lifecycle.State.RESUMED` check (`BhNotesNavHost.kt:91, 96`). |
| `CA-04`–`CA-06` & Minor polish | **RESOLVED** | `savedStateHandle` cleanup, `note == null` external-delete handling, atomic `editorDialog.update`, `contentDescription = null` in `NoteCard`, `0L` empty-query debounce bypass, shared `DateFormatters.formatDateTime`. |
| `SEC-M1`, `SEC-M2`, `SEC-L4` | **RESOLVED** | `.github/workflows/android-build.yml`: `permissions: contents: read`, all 4 actions pinned to 40-char SHAs, `retention-days: 14`, `-Xmx3072m`, SDK 36 provisioning. |
| `SEC-L1`, `SEC-L2` | **RESOLVED** | `bh_notes.db-journal` excluded in both backup XMLs; `Log.i` stripped in `proguard-rules.pro`. |
| `#22` Build config | **RESOLVED** | `app/build.gradle.kts` migrated to `compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }`; `gradle.properties` Termux comment updated. |

No regressions detected across the inspected diffs. Note: **no Gradle build, KSP schema export, unit tests, UI tests, or runtime security checks have executed locally** (`ADR-011`).

