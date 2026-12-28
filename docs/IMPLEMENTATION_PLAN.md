# BH Notes — Build Feasibility & Implementation Plan (Task #12)

- **Task:** `#12` (Phase 1 / Feasibility & Implementation Approach)
- **Owner:** LeadProgrammer
- **Status:** `COMPLETED` (Planning & feasibility artifact — zero app code written)
- **References:** [DATABASE_SPEC.md](./DATABASE_SPEC.md) · [DECISIONS.md](./DECISIONS.md) (`ADR-001`–`ADR-011`)

---

## 1. Host Environment & Build Feasibility

Per ProjectManager's verified read-only host audit on Android Termux (`aarch64`):
- **Available:** `git`, `adb`, ~45 GB free disk, ~2.7 GiB free RAM (10 GiB total).
- **Missing (Blocker for local APK compilation — `ADR-011`):** `java`/`javac`, `gradle`, `kotlinc`, Android SDK (`sdkmanager`), `aapt2`; `JAVA_HOME` and `ANDROID_HOME` unset.

### Recommended Build Strategy (Two Paths)
1. **Path A — External CI / Android Studio (Recommended for Reliability):**
   - Generate the standard Gradle project locally, validate static files, and run APK/test compilation on `x86_64` CI (e.g., GitHub Actions) or Android Studio. Zero Termux `aapt2` lag and zero OOM risk.
2. **Path B — Local Termux `aarch64` Build (Fallback, Requires Boss Approval to Install):**
   - Install OpenJDK 17, Android SDK command-line tools, and Termux native `aapt2` (only after explicit approval).
   - Mandatory memory/tooling overrides in `gradle.properties`:
     ```properties
     android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2
     org.gradle.jvmargs=-Xmx1024m -XX:+UseG1GC
     org.gradle.parallel=false
     kotlin.compiler.execution.strategy=in-process
     ```
   - Invoke Gradle with `--no-daemon --max-workers=1` to stay within ~2.7 GiB free RAM.

### Code-Level Feasibility
- **High feasibility:** Single-module `:app` offline-first MVVM (`ADR-001`) with manual DI (`AppContainer`), Room `2.8.5` + KSP `2.3.15+` (`ADR-002`), and DataStore `1.3.0` keeps annotation processing, compile time, and RAM usage minimal.
- **No Hilt, no KAPT, no FTS4, no SQLCipher** for MVP significantly reduces build failures and dependency surface.

---

## 2. Phase 4 — Project Setup Sequence (Gated on `ADR-011` for Build Verification)

1. Initialize Git repo and standard Android project skeleton under `projects/BH Notes/` (`settings.gradle.kts`, root `build.gradle.kts`, `gradle/libs.versions.toml`, `:app/build.gradle.kts`, `gradle.properties`).
2. Configure Kotlin `2.3.20`, AGP `8.13.x`, KSP `2.3.15+`, Compose BOM `2026.12.00`, Room `2.8.5` with `room { schemaDirectory("$projectDir/schemas") }`, DataStore `1.3.0`, Navigation Compose `2.10.2`, Lifecycle `2.11.1`.
3. Add `AndroidManifest.xml` (`allowBackup="false"`, zero `INTERNET`/storage permissions, `exported="false"` on non-launcher components) + `data_extraction_rules.xml` & `backup_rules.xml` (`ADR-005`).
4. Establish shared package layout (`com.bhnotes.app`: `di/`, `model/`, `data/local/{db,prefs}/`, `data/repository/`, `ui/{navigation,theme,components,screens/{home,editor,categories}}/`).
5. Verify initial skeleton compiles cleanly (via Path A or Path B once `ADR-011` is resolved) and commit exported baseline.

---

## 3. Phase 5 — Implementation Sequencing & Parallel Workstreams

Execute in dependency order so developers can work in parallel without blocking each other:

| Stage | Workstream / Owner | Deliverables | Depends On |
|---|---|---|---|
| **5.1 Data Layer** | DatabaseEngineer | `CategoryEntity`, `NoteEntity` (exact `@Index(name=...)`, `ColumnInfo.NOCASE`, `SET_NULL` FK), `NoteDao`, `CategoryDao` (`COUNT(n.id)`, escaped `LIKE`, separate `updated_at`-safe queries), `BhNotesDatabase`, exported `1.json`. | Phase 4 setup |
| **5.1 Theme & Prefs** | BackendDeveloper | Singleton `preferencesDataStore("settings")` with `IOException` fallback + `ReplaceFileCorruptionHandler`, `ThemePreferencesRepository`. *(Parallel with Data Layer)* | Phase 4 setup |
| **5.2 Core Services** | BackendDeveloper | `NoteRepository` (per-note `Mutex`, state machine, bounded tombstone `256` / `30 min` TTL, stale-editor `0`-row signal), `CategoryRepository` (`@Transaction` + `Mutex` Unicode dup check), UTF-8 byte validators (`ADR-009`), injectable `Clock`, `AppContainer`. | 5.1 |
| **5.3 UI Foundation** | FrontendDeveloper | Material 3 Light/Dark `ColorScheme`, `Typography`, spacing tokens, reusable `ui/components/` (`NoteCard`, `SearchInputBar`, `CategoryChipRow`, `SaveStatusBadge`, `EmptyStateView`, `ConfirmDeleteDialog`). *(Parallel with 5.2)* | Phase 4 setup |
| **5.4 Feature Screens** | FrontendDeveloper + LeadProgrammer | `NotesListScreen` (`home`), `NoteEditorScreen` (`editor?noteId={noteId}`, debounced autosave + `NonCancellable` flush + `SavedStateHandle` + `imePadding()` + delete/back race guard), `CategoryManageScreen` (`categories`), `NavHost` wiring. | 5.2, 5.3 |
| **5.5 Integration & Hardening** | LeadProgrammer | End-to-end wiring review, verify zero `REPLACE` calls, zero content logging, UTF-8 byte validation wired before all DB writes, build release/debug configs with `fallbackToDestructiveMigration()` absent. | 5.4 |

---

## 4. Technical Risks & Developer Guardrails

- **Auto-save vs. delete race:** Never call `dao.insertNote` as a fallback when `update` returns `0` rows. All writes flow through the per-note `Mutex`.
- **Keyboard & inset clipping:** Test `NoteEditorScreen` with `imePadding()` + `navigationBarsPadding()` early so body text and Created/Modified footer remain reachable.
- **Unicode category races:** Keep the repository `Mutex` wrapping Room `@Transaction` for both create and rename.
- **Multi-byte overflow:** Validate `toByteArray(Charsets.UTF_8).size` (not `.length`) before hitting Room (`ADR-009`).
- **Low-RAM OOM on Termux:** Never run parallel Gradle workers or KAPT if building locally.

---

## 5. Exit Criteria Before Phase 6 (Code Review) & Phase 8 (QA)
- All 10 core features implemented in real project files (zero mock/placeholder persistence).
- `1.json` Room schema committed and matching `DATABASE_SPEC.md`.
- Unit/DAO/concurrency tests (`DB-01`–`DB-12`) written and executed in the chosen build environment.
- Independent handoff to `CodeReviewer` (Phase 6), `SecurityEngineer` (Phase 7), and `SoftwareTester` (Phase 8).
