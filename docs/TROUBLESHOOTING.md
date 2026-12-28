# BH Notes — Troubleshooting Guide

> Covers known build-environment constraints (`ADR-011`), Gradle/Room/KSP issues, and runtime edge cases documented during Phases 1–7.

---

## 1. Build & Environment Issues

### `java`, `gradle`, `sdkmanager`, or `aapt2` not found
- **Cause (`ADR-011`):** The current Termux/AntiGem `aarch64` host does not have an Android build toolchain installed (`JAVA_HOME` and `ANDROID_HOME` are unset).
- **Fix:** Use **Path A (GitHub Actions CI)** via [.github/workflows/android-build.yml](../.github/workflows/android-build.yml) or **Path B (Android Studio on desktop)**. See [INSTALLATION.md](INSTALLATION.md).

### `./gradlew: No such file or directory`
- **Cause:** `gradlew` and `gradle/wrapper/` have not been generated yet.
- **Fix:** Run `gradle` directly via CI (`gradle/actions/setup-gradle` installs `8.13`), or generate the wrapper once Gradle is available:
  ```bash
  gradle wrapper --gradle-version 8.13
  ```

### `aapt2` fails on Termux / `aarch64`
- **Cause:** Official Google Android build-tools ship `aapt2` for `x86_64`, not `aarch64`. Additionally, Termux-packaged `aapt2` can lag behind `compileSdk 36` resource formats.
- **Fix:** If using a local Termux build (Path C), verify the override in [gradle.properties](../gradle.properties) uses this host's actual binary prefix:
  ```properties
  android.aapt2FromMavenOverride=/data/user/0/ai.antigem/files/usr/bin/aapt2
  ```
  If resource format errors persist, switch to Path A (CI) or Path B (Android Studio).

### OutOfMemoryError / process killed during Gradle build
- **Cause:** Low available RAM (`~3.1 GiB` free on host).
- **Fix:**
  - **Local Termux:** Keep `-Xmx1024m` in `gradle.properties` and pass `--no-daemon --max-workers=1`.
  - **CI (`ubuntu-latest`):** Workflow overrides heap with `-Dorg.gradle.jvmargs="-Xmx3072m -XX:+UseG1GC -Dfile.encoding=UTF-8"`.

### `SDK location not found` or missing Platform `36`
- **Fix (CI):** Already handled by the `Ensure Android SDK Platform 36 is installed` step in `android-build.yml`.
- **Fix (Desktop):** Install **Android SDK Platform 36** and **Build-Tools 36.0.0** via Android Studio SDK Manager (or set `ANDROID_HOME` / `local.properties`).

---

## 2. Database, DataStore & Persistence Issues

### Room schema export (`1.json`) missing
- **Cause:** KSP/Room annotation processing has not executed yet (or failed before compilation finished).
- **Fix:** Run `:app:assembleDebug` via CI or Android Studio; schema files are configured to write to `app/schemas/` and upload as the `bh-notes-room-schemas` CI artifact. Commit `1.json` to version control for migration testing.

### Note save rejected (too large)
- **Cause (`ADR-009`):** Input exceeded UTF-8 byte limits designed to prevent SQLite `CursorWindow` (~2 MB) crashes:
  - Title: `≤ 1,024` UTF-8 bytes
  - Body: `≤ 524,288` UTF-8 bytes
  - Category name: trimmed, `≤ 50` chars / `200` UTF-8 bytes
- **Fix:** Shorten multi-byte/emoji text or split very large notes into separate notes.

### Duplicate category error for differently cased or Unicode names
- **Expected behavior:** Category names are checked case-insensitively and normalized (`NFC` + `lowercase(Locale.ROOT)`) inside a Room `@Transaction` + `Mutex` (`CategoryDao`). Choose a distinct name.

### Deleted note shows `"This note was deleted"` and returns home
- **Expected behavior (`ADR-010`):** Targeted `UPDATE ... WHERE id = :id` affected `0` rows (deleted elsewhere). BH Notes intentionally refuses to re-insert the note to avoid resurrecting deleted data.

### DataStore `settings` corruption or read error
- **Expected behavior:** `ThemePreferences` catches `IOException` (falling back to `emptyPreferences()`) and configures `ReplaceFileCorruptionHandler` so theme mode safely resets to `SYSTEM` without crashing.

---

## 3. Security & Release Checks

### Backup appears empty / notes not transferred by Android Auto Backup
- **Expected behavior (`ADR-005`):** `android:allowBackup="false"` is intentionally set, and both `data_extraction_rules.xml` (API 31+) and `backup_rules.xml` (API 24–30) exclude `bh_notes.db`, `-wal`, `-shm`, `-journal`, and `datastore/settings.preferences_pb` to protect privacy and prevent partial WAL backup corruption.

### Sensitive data or logging checks
- Release ProGuard rules ([proguard-rules.pro](../app/proguard-rules.pro)) strip `Log.v`, `Log.d`, and `Log.i`. Never commit `*.jks`, `*.keystore`, or `keystore.properties` (excluded by `.gitignore`).

---

## 4. Reporting Bugs

When logging a defect, include:
1. Build path used (CI run ID, Android Studio, or Termux) and Android API level.
2. Exact steps to reproduce and expected vs. actual behavior.
3. Relevant test ID from [TEST_PLAN.md](TEST_PLAN.md) (`FT-*`, `DB-*`, `EC-*`, `SEC-*`).
4. Never attach personal note contents or unredacted secrets to issue reports.
