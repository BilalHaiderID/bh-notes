# BH Notes — Database Specification (v1.0 — FINAL)

- **Task:** `#8` (Phase 1 / Database Design)
- **Status:** `COMPLETED` (Finalized autonomously under DevForce Master SOP)
- **Engine:** Room `2.8.5` (`androidx.room`, SQLite, WAL journaling enabled by default, foreign keys enforced)
- **Database File:** `bh_notes.db` · **Schema Version:** `1` · **Schema Export:** `exportSchema = true`
- **Owner:** DatabaseEngineer (reviewed by SoftwareArchitect, TechnicalResearcher, BackendDeveloper, SecurityEngineer, CodeReviewer)

---

## 1. Approved Policy Decisions (Locked for v1)

| # | Decision | Final Approved Value |
|---|---|---|
| 1 | Pin timestamp policy | Keep `updated_at` **unchanged** on pin/unpin. **Only title/body edits change `updated_at`.** |
| 2 | Category deletion | `ON DELETE SET NULL` — notes move to *Uncategorized* without changing `updated_at`. |
| 3 | Android Auto Backup | `android:allowBackup="false"`; exclude `bh_notes.db`, `-wal`, `-shm`, and DataStore `settings` in `dataExtractionRules` (API 31+) and `fullBackupContent` (API 24–30). |
| 4 | Encryption at rest | Android app sandbox + device File-Based Encryption (FBE). No SQLCipher in MVP (revisit only if sensitive-data scope is added). |
| 5 | Search engine | Parameterized escaped `LIKE :pattern ESCAPE '\'` for MVP. FTS4 reserved for `Migration(1, 2)` if scale requires. |
| 6 | Screenshots / Recents | Allow normally (`FLAG_SECURE` not set). |

---

## 2. Configuration & Dependencies

- **Kotlin / KSP / Room:** Kotlin `2.3.20`, KSP `2.3.15+`, Room `2.8.5` (`room-runtime`, `room-ktx`, `room-compiler` via `ksp`).
- **Schema Export:** Room Gradle Plugin `room { schemaDirectory("$projectDir/schemas") }` (fallback: `ksp { arg("room.schemaLocation", "$projectDir/schemas") }`). Commit generated `1.json` to version control for `MigrationTestHelper`.
- **Destructive Migrations:** `fallbackToDestructiveMigration()` is **strictly forbidden** in release builds.
- **Non-SQLite Storage:** Theme preference (`LIGHT` / `DARK` / `SYSTEM`) lives in a **singleton** Preferences DataStore `1.3.0` (`val Context.dataStore by preferencesDataStore(name = "settings")`) wired via `AppContainer`, with `IOException` → `emptyPreferences()` fallback and `ReplaceFileCorruptionHandler`.

---

## 3. Tables, Columns & Exact Room Annotations

### 3.1 `categories`

| Column | SQLite Type | Constraints / Room Annotations | Notes |
|---|---|---|---|
| `id` | `INTEGER` | `@PrimaryKey(autoGenerate = true)` (`Long`) | Monotonic, never reused in normal flow |
| `name` | `TEXT` | `NOT NULL`, `@ColumnInfo(collate = ColumnInfo.NOCASE)` | Trimmed, 1..50 chars (and <= 200 UTF-8 bytes) |
| `created_at` | `INTEGER` | `NOT NULL` (`Long`) | UTC epoch ms, immutable after insert |

- **Explicit Unique Index:**
  `@Index(name = "idx_categories_name_nocase", value = ["name"], unique = true)`
  *(Note: Room forbids `collate` inside `@Index`; `ColumnInfo.NOCASE` sits on `name`.)*
- **Unicode Duplicate Safety:** SQLite `COLLATE NOCASE` folds ASCII only (`A–Z`/`a–z`). All category create/rename operations MUST perform `trim()` + locale-safe normalized case-folding (`lowercase(Locale.ROOT)` / NFC) check + write inside a single **Room `@Transaction`** (serialized with a repository `Mutex`) so concurrent Unicode duplicates cannot slip through.

### 3.2 `notes`

| Column | SQLite Type | Constraints / Room Annotations | Notes |
|---|---|---|---|
| `id` | `INTEGER` | `@PrimaryKey(autoGenerate = true)` (`Long`) | Monotonic, never reused in normal flow |
| `title` | `TEXT` | `NOT NULL DEFAULT ''` | Validated by UTF-8 byte cap (max 1 KB / 1,024 UTF-8 bytes; soft UI cap 200 chars) |
| `body` | `TEXT` | `NOT NULL DEFAULT ''` | Validated by **UTF-8 byte cap** (max **512 KB / 524,288 UTF-8 bytes**) to stay safely under Android SQLite `CursorWindow` (~2 MB) including multi-byte emoji/non-ASCII |
| `category_id` | `INTEGER` | `NULL`, FK → `categories(id)`, `onDelete = ForeignKey.SET_NULL` | `null` = *Uncategorized* |
| `is_pinned` | `INTEGER` | `NOT NULL DEFAULT 0` (`Boolean`) | Floats note to *Pinned* section |
| `created_at` | `INTEGER` | `NOT NULL` (`Long`) | UTC epoch ms, immutable after insert |
| `updated_at` | `INTEGER` | `NOT NULL` (`Long`) | UTC epoch ms; **changed ONLY when `title` or `body` content changes** |

- **Explicit Indexes:**
  - `@Index(name = "idx_notes_pin_updated", value = ["is_pinned", "updated_at"], orders = [Index.Order.DESC, Index.Order.DESC])`
  - `@Index(name = "idx_notes_category_pin_updated", value = ["category_id", "is_pinned", "updated_at"], orders = [Index.Order.ASC, Index.Order.DESC, Index.Order.DESC])` *(serves both FK lookup on `category_id` and category-filtered sort)*

---

## 4. `updated_at` Consistency Matrix (Strictly Enforced)

| Operation | Updates `updated_at`? | Rule |
|---|---|---|
| Create note (`@Insert`) | Yes (`created_at = updated_at = now`) | Only if trimmed `title` or `body` is non-blank |
| Edit `title` and/or `body` | **Yes (`updated_at = now`)** | Skip write entirely if content unchanged |
| Assign/clear `category_id` | **No** | Dedicated query; leaves `updated_at` untouched |
| Toggle `is_pinned` | **No** | Dedicated query; leaves `updated_at` untouched |
| Category deleted (`SET NULL`) | **No** | SQLite FK sets `category_id = NULL` only |
| Open/close note with no edits | **No** | Dirty-check skips `UPDATE` |

---

## 5. Race-Safe DAO & Validation Contract

All queries use parameterized Room bindings (zero string concatenation). **Never use `OnConflictStrategy.REPLACE` on notes.**

1. **Insert Note:**
   `@Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertNote(note: NoteEntity): Long`
2. **Update Content (Title/Body Only):**
   `UPDATE notes SET title = :title, body = :body, updated_at = :updatedAt WHERE id = :id` → returns `Int` (`rowsUpdated`).
   - Category assignment is intentionally **separate** so changing a category never bumps `updated_at`.
3. **Update Category Only:**
   `UPDATE notes SET category_id = :categoryId WHERE id = :id` → returns `Int`.
4. **Update Pin Only:**
   `UPDATE notes SET is_pinned = :isPinned WHERE id = :id` → returns `Int`.
5. **Delete Note:**
   `DELETE FROM notes WHERE id = :id` → returns `Int`.
6. **Feed & Search (`Flow<List<NoteEntity>>`):**
   Filter by `All`, `category_id IS NULL` (*Uncategorized*), or `category_id = :categoryId`, plus optional escaped `LIKE :pattern ESCAPE '\'` (`%`, `_`, `\` escaped before wrapping with `%...%`). Order: `ORDER BY is_pinned DESC, updated_at DESC`.
7. **Category Counts (`Flow<List<CategoryWithCount>>`):**
   ```sql
   SELECT c.id, c.name, c.created_at, COUNT(n.id) AS note_count
   FROM categories c
   LEFT JOIN notes n ON n.category_id = c.id
   GROUP BY c.id
   ORDER BY c.name COLLATE NOCASE ASC
   ```
   *(Explicitly `COUNT(n.id)` — NOT `COUNT(*)` — so empty categories report `0`.)*
8. **Transactional Category Create / Rename:**
   Wrapped in `@Transaction` (plus repository `Mutex`): normalize (`trim()` + Unicode case-fold), query existing categories for case-folded collision, reject with typed `DuplicateCategoryError`, else `@Insert(ABORT)` / `@Update`.
9. **UTF-8 Byte Validation (Before DB Write):**
   Measure `text.toByteArray(Charsets.UTF_8).size` (NOT `String.length`). Reject or block persistence with typed `ValidationError.BodyTooLarge` / `TitleTooLarge` / `CategoryNameTooLarge` before hitting SQLite.

---

## 6. Concurrency, Tombstone Lifecycle & Stale-Editor Behavior

### 6.1 State Machine & Per-Note `Mutex`
Each editor session tracks: `NEW_UNSAVED → CREATING → SAVED(id) → DELETING → DELETED`, with a monotonic `revision: Long` counter. All `insert`, `update`, and `delete` operations acquire the per-note `Mutex`.

### 6.2 Bounded Tombstone Set
- **Contents:** Numeric `noteId: Long` values **only** (never note titles, bodies, or metadata).
- **Bound & Pruning Policy:** Maintain an in-memory `LinkedHashMap<Long, Long>` (mapping `noteId → deletedAtEpochMs`, access/insertion ordered) guarded by a `Mutex`:
  - **Hard cap:** Maximum **`256` entries** (evict oldest entries when size > 256).
  - **TTL expiry:** Prune entries older than **`30 minutes`** on insert and periodically on repository writes.
  - **Scope:** In-memory only (process death resets it; SQLite `AUTOINCREMENT` prevents ID reuse within normal operation).
  - **Future restore rule:** Clear the tombstone set completely if import/restore functionality is ever added.

### 6.3 Stale-Editor Behavior When `UPDATE` Affects `0` Rows
If any content, pin, or category `UPDATE` returns `rowsUpdated == 0`:
1. **Never fall back to `@Insert`** (prevents resurrecting deleted notes).
2. Transition editor state immediately to `DELETED` and cancel any pending debounce `Job`.
3. Add `noteId` to the bounded tombstone set.
4. Emit a one-shot UI event: show a non-blocking `Snackbar` (**"This note was deleted"**) and navigate cleanly back to `home` without saving a ghost draft.

### 6.4 Delete & Lifecycle Flush
- Confirmed delete sets `DELETING`, cancels debounce `Job`, acquires the per-note `Mutex` (if initial `INSERT` is in flight, awaits the new `noteId` and deletes it), executes `DELETE ... WHERE id = :id` inside `NonCancellable`, transitions to `DELETED`, and records the tombstone.
- `onPause` / `onStop` / Back executes a `NonCancellable` flush **only if** state is `NEW_UNSAVED` (non-blank) or `SAVED` with `revision > lastPersistedRevision`.

---

## 7. Security & Logging Rules
- Zero logging of note titles, bodies, category names, or search queries (log error types/codes only).
- `android:exported="false"` on all components except launcher `Activity`; zero `INTERNET` or storage permissions.
- `SavedStateHandle` holds draft fields (`noteId`, `title`, `body`, `categoryId`, `revision`) to recover from process death mid-debounce; cleared on delete or clean discard.

---

## 8. Required Automated Test Matrix (DAO, Schema & Concurrency)

| Test ID | Category | Verification |
|---|---|---|
| `DB-01` | Schema (`1.json`) | Verify exported `1.json` contains tables `notes`, `categories`, exact index names (`idx_notes_pin_updated`, `idx_notes_category_pin_updated`, `idx_categories_name_nocase`), `NOCASE` collation, and `SET_NULL` FK. |
| `DB-02` | FK Integrity | Deleting a category moves assigned notes to `category_id = NULL` (*Uncategorized*) and leaves `updated_at` unchanged. |
| `DB-03` | Category Counts | `LEFT JOIN` with `COUNT(n.id)` returns `0` for empty categories and exact counts for populated ones. |
| `DB-04` | Duplicates (ASCII + Unicode) | ASCII (`"Work"` vs `"work"`) rejected at DB index; Unicode (e.g., `"Café"` vs `"café"`) rejected inside `@Transaction` even under concurrent calls. |
| `DB-05` | `updated_at` Policy | Title/body edit bumps `updated_at`; unchanged content skip leaves `updated_at`; pin toggle leaves `updated_at`; category assign/clear leaves `updated_at`. |
| `DB-06` | Escaped `LIKE` Search | Queries containing `%`, `_`, and `\` match literal characters only and combine accurately with `All` / `Uncategorized` / specific category filters. |
| `DB-07` | UTF-8 Byte Validation | Multi-byte emoji/non-ASCII payload exceeding byte cap is rejected before hitting SQLite (no `CursorWindow` crash). |
| `DB-08` | Zero-Row Update (Stale Editor) | Content/pin/category `UPDATE` returning `0` rows does NOT re-insert, flips state to `DELETED`, records tombstone, and emits Snackbar + back navigation event. |
| `DB-09` | Delete During Debounce | Confirming delete while debounce timer is pending cancels write and leaves `0` rows in DB. |
| `DB-10` | Delete Mid-Initial-`INSERT` | Confirming delete while initial `INSERT` is in flight awaits generated `id` and deletes it immediately (zero orphan rows). |
| `DB-11` | Tombstone Bounds & TTL | Adding > 256 tombstones evicts oldest entries (`size <= 256`); entries older than 30 min are pruned; no note text is stored. |
| `DB-12` | Backup Rules Config | Verify `AndroidManifest.xml`, `data_extraction_rules.xml`, and `backup_rules.xml` exclude `bh_notes.db`, `-wal`, `-shm`, and DataStore `settings`. |
