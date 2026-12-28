# BH Notes — Phase 7 Independent Security Review (`SECURITY_REVIEW_P7.md`)

- **Task:** `#23` (Phase 7 — Security Review) · Re-verification `#28`
- **Reviewer:** SecurityEngineer
- **Date:** 2026-12-28
- **Scope:** Static security audit of Manifest, backup XMLs, Room DAOs, SQL escaping, input validation, logging/data protection, R8 release config, `.gitignore`, and GitHub Actions CI workflow.
- **Verification Status:** **STATIC VERIFICATION COMPLETE — RUNTIME `UNTESTED`** (Uncompiled and untested locally; JDK/Gradle/SDK/`aapt2` missing per `ADR-011`).
- **Verdict:** **`HARDENING VERIFIED (STATIC ONLY)`** — 0 Critical, 0 High, 2 Medium (`SEC-M1`, `SEC-M2`) **RESOLVED**, 4 Low (`SEC-L1`–`SEC-L4`) **RESOLVED / VERIFIED**. Runtime checks `SEC-01`–`SEC-03` and `SEC-RT-01`–`SEC-RT-04` remain **`UNTESTED`**.

---

## 1. Area-by-Area Audit Results

| Area | Files Inspected | Result | Evidence |
|---|---|---|---|
| **Manifest & Permissions** | `app/src/main/AndroidManifest.xml` | **PASS** | Zero unnecessary permissions (no `INTERNET`, no external storage). `allowBackup="false"`. Only launcher `MainActivity` is `exported="true"`. |
| **Backup Exclusion XMLs** | `res/xml/data_extraction_rules.xml`, `res/xml/backup_rules.xml` | **PASS** | Both `<cloud-backup>` and `<device-transfer>` (API 31+) and `<full-backup-content>` (API 24–30) exclude `bh_notes.db`, `-wal`, `-shm`, `datastore/settings.preferences_pb`, and `datastore/`. |
| **SQL Injection & Escaping** | `NoteDao.kt`, `CategoryDao.kt`, `SqlEscaper.kt` | **PASS** | 100% parameterized Room `@Query` bindings. Zero `rawQuery`, `SimpleSQLiteQuery`, or `execSQL`. `SqlEscaper.escapeLike()` escapes `\`, `%`, `_` in a single pass, paired with `ESCAPE '\'`. |
| **Input Validation & Bounds** | `TextValidators.kt`, `NotesRepository.kt`, `CategoryRepository.kt` | **PASS** | UTF-8 byte caps enforced before DB writes (`title <= 1,024 B`, `body <= 524,288 B`, `category <= 50 chars / 200 B`). Prevents `CursorWindow` (~2 MB) crashes. |
| **Safe Writes / No Data Loss** | `NoteDao.kt`, `BhNotesDatabase.kt`, `AppContainer.kt` | **PASS** | Zero `OnConflictStrategy.REPLACE`. Zero `fallbackToDestructiveMigration()`. |
| **Logging, Secrets & Network** | Grep across `app/src` and `.github/` | **PASS** | Zero `Log.*`, `println`, `printStackTrace`, hardcoded secrets/API keys/tokens, `WebView`, `OkHttp`, or `HttpURLConnection`. `StorageError` captures only `e.javaClass.simpleName` (no note text). |
| **In-Memory Data Hygiene** | `TombstoneStore.kt`, `ThemePreferences.kt` | **PASS** | Tombstone stores numeric `noteId: Long` and timestamps only (no note content), capped at `256` entries / `30 min` TTL, guarded by `Mutex`. `ThemePreferences` uses singleton DataStore with `IOException` fallback and `ReplaceFileCorruptionHandler`. |
| **Release Build & R8** | `app/build.gradle.kts`, `app/proguard-rules.pro` | **PASS (Low notes)** | Release sets `isMinifyEnabled = true`, `isShrinkResources = true`, `isDebuggable = false`. ProGuard strips `Log.v`/`Log.d`. |
| **CI Workflow Security** | `.github/workflows/android-build.yml` | **HARDENING RECOMMENDED** | See `SEC-M1`, `SEC-M2`, `SEC-L4` below. |

---

## 2. Findings & Practical Remediation

### Medium (CI Supply-Chain & Least Privilege)

#### `SEC-M1` — Missing explicit `permissions:` block in GitHub Actions workflow
- **Location:** `.github/workflows/android-build.yml`
- **Impact:** Without explicit `permissions`, `GITHUB_TOKEN` inherits repository default privileges (which may include write scopes unnecessarily for a build-and-test job).
- **Remediation:** Add a top-level read-only block:
  ```yaml
  permissions:
    contents: read
  ```

#### `SEC-M2` — Mutable GitHub Action version tags
- **Location:** `.github/workflows/android-build.yml` (`actions/checkout@v4`, `actions/setup-java@v4`, `gradle/actions/setup-gradle@v4`, `actions/upload-artifact@v4`)
- **Impact:** Moving major tags can pull upstream updates automatically, increasing supply-chain exposure.
- **Remediation:** Pin each action to a verified full commit SHA (keeping the `# v4.x.x` comment for readability) when enabling CI.

### Low (Defense-in-Depth)

- **`SEC-L1` — Exclude `bh_notes.db-journal`:** Add `<exclude domain="database" path="bh_notes.db-journal" />` to both backup XMLs in case journal mode ever changes from WAL.
- **`SEC-L2` — Also strip `Log.i` in ProGuard:** Optionally add `public static int i(...);` to `-assumenosideeffects class android.util.Log` to guard against verbose third-party library logs in release builds.
- **`SEC-L3` — Release signing hygiene:** No release `signingConfig` is present yet (expected for MVP debug builds). If signing is added later, inject keystore credentials via environment variables/CI secrets only — never commit `.jks`/`.keystore` files or passwords.
- **`SEC-L4` — CI artifact retention:** Add `retention-days: 7` (or `14`) to `actions/upload-artifact@v4` steps to limit artifact persistence.

---

## 3. Residual Risk & Disclaimer

- Static audit only: compilation, R8 shrinking behavior, KSP schema export (`1.json`), and runtime behavior (`SEC-01`–`SEC-03` and `SEC-RT-01`–`SEC-RT-04` in `docs/TEST_PLAN.md`) remain **`UNTESTED`** until built and executed in a working toolchain (`ADR-011`).
- Consistent with `ADR-005` and `ADR-006`, BH Notes relies on the Android app sandbox + device-level File-Based Encryption (no SQLCipher, `FLAG_SECURE` off). No offline mobile app can guarantee complete protection against physical access on an unlocked or rooted device.

---

## 4. Finding-by-Finding Resolution Table (Task `#28` Independent Re-Verification)

Re-inspected directly on disk on 2026-12-28. All 6 findings from `#23` are resolved statically; **runtime verification remains `UNTESTED`**.

| ID | Severity | File Verified | Static Status | Evidence |
|---|---|---|---|---|
| **`SEC-M1`** | Medium | `.github/workflows/android-build.yml` (`L10–11`) | **RESOLVED (static)** | Top-level `permissions: contents: read` enforces least-privilege `GITHUB_TOKEN`. |
| **`SEC-M2`** | Medium | `.github/workflows/android-build.yml` (`L23, L26, L37, L48, L56`) | **RESOLVED (static)** | All 4 actions pinned to 40-char commit SHAs (`checkout`, `setup-java`, `setup-gradle`, `upload-artifact`) with `# v4` comments. |
| **`SEC-L1`** | Low | `res/xml/data_extraction_rules.xml` (`L8, L16`), `res/xml/backup_rules.xml` (`L7`) | **RESOLVED (static)** | `bh_notes.db-journal` explicitly excluded in `<cloud-backup>`, `<device-transfer>`, and `<full-backup-content>`. |
| **`SEC-L2`** | Low | `app/proguard-rules.pro` (`L8–12`) | **RESOLVED (static)** | `public static int i(...);` added to `-assumenosideeffects class android.util.Log` alongside `v` and `d`. |
| **`SEC-L3`** | Low | `.gitignore` (`L7, L13–15`) | **VERIFIED (static)** | Already excludes `*.jks`, `*.keystore`, `keystore.properties`, and `local.properties`. Re-check whenever release signing is added. |
| **`SEC-L4`** | Low | `.github/workflows/android-build.yml` (`L53, L61`) | **RESOLVED (static)** | `retention-days: 14` configured on both `upload-artifact` steps (APK + Room schemas). |

### Remaining Runtime Security Verification (`UNTESTED` — blocked on `ADR-011`)
- `SEC-01` (Manifest/permissions/exported check on built APK)
- `SEC-02` (Logcat canary-string check)
- `SEC-03` (Release APK `debuggable=false`, R8 `Log` stripping, Room/DataStore intact)
- `SEC-RT-01`–`SEC-RT-04` (Backup/transfer exclusions, cold-restart & DataStore corruption recovery, input bounds/error handling, stale-editor tombstone hygiene)
