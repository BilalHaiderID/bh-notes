# BH Notes — Installation & Build Guide

> **Current Verification Status:** No APK has been compiled or tested locally yet (`ADR-011`). This host (`aarch64` Termux/AntiGem) does not have JDK 17+, Gradle, Kotlin compiler, Android SDK, or `aapt2` installed.

---

## 1. Project Requirements & Pinned Stack

From [gradle/libs.versions.toml](../gradle/libs.versions.toml) and [app/build.gradle.kts](../app/build.gradle.kts):

| Component | Version / Value |
|---|---|
| JDK | `17` (`temurin` in CI) |
| Gradle | `8.13` *(no `gradlew` wrapper committed yet — see Path A/B)* |
| Android Gradle Plugin | `8.13.0` |
| Kotlin / KSP | `2.3.20` / `2.3.15` |
| `minSdk` / `compileSdk` / `targetSdk` | `24` / `36` / `36` |
| Jetpack Compose BOM | `2026.12.00` (Material 3) |
| Room (SQLite) | `2.8.5` (`exportSchema = true`, `app/schemas/`) |
| Preferences DataStore | `1.3.0` |
| Navigation Compose / Lifecycle | `2.10.2` / `2.11.1` |

---

## 2. Build Path A — GitHub Actions CI *(Recommended)*

The repository includes a least-privilege, SHA-pinned workflow at [.github/workflows/android-build.yml](../.github/workflows/android-build.yml).

1. **Approve and push** `projects/BH Notes/` to a GitHub repository *(requires Product Owner approval before any external push)*.
2. Trigger the **Android CI Build** workflow (runs on push/PR to `main`/`master`, or manually via `workflow_dispatch`).
3. The workflow performs:
   - Installs JDK `17` (Temurin) and ensures `platforms;android-36` + `build-tools;36.0.0`.
   - Sets up Gradle `8.13` (`gradle/actions/setup-gradle`).
   - Runs:
     ```bash
     gradle --no-daemon -Dorg.gradle.jvmargs="-Xmx3072m -XX:+UseG1GC -Dfile.encoding=UTF-8" :app:assembleDebug
     gradle --no-daemon -Dorg.gradle.jvmargs="-Xmx3072m -XX:+UseG1GC -Dfile.encoding=UTF-8" :app:testDebugUnitTest
     ```
   - Uploads artifacts (`retention-days: 14`):
     - `bh-notes-debug-apk` (`app/build/outputs/apk/debug/*.apk`)
     - `bh-notes-room-schemas` (`app/schemas/`)
4. Download `bh-notes-debug-apk` and install on a connected device via `adb` (already available on this host):
   ```bash
   adb install -r app-debug.apk
   ```

> **Note:** Instrumented tests (`androidTest`: `BhNotesDatabaseTest`, `BhNotesUiTest`) require an Android emulator or physical device and are not executed by this headless workflow.

---

## 3. Build Path B — Android Studio (Desktop)

1. Copy/clone the `BH Notes/` directory to a desktop machine with **Android Studio** (JDK 17+ and Android SDK Platform 36).
2. Open the folder as a Gradle project and let Android Studio sync dependencies.
3. Optional: generate the Gradle Wrapper files for future CLI/Android Studio convenience:
   ```bash
   gradle wrapper --gradle-version 8.13
   ```
4. Build and run unit/instrumented tests:
   ```bash
   ./gradlew :app:assembleDebug
   ./gradlew :app:testDebugUnitTest
   ./gradlew :app:connectedDebugAndroidTest   # requires emulator or device
   ```

---

## 4. Build Path C — Local Termux `aarch64` *(Fallback / High Risk)*

Not currently installed or recommended due to ~`3.1 GiB` available RAM and potential Termux `aapt2` lag behind API `36`. Only use if explicitly approved to install local packages:

1. Install JDK 17, Gradle/SDK tools, and Termux `aapt2`.
2. In [gradle.properties](../gradle.properties), uncomment the host-specific override (verified binary prefix on this device):
   ```properties
   android.aapt2FromMavenOverride=/data/user/0/ai.antigem/files/usr/bin/aapt2
   ```
3. Run memory-capped Gradle builds with no daemon:
   ```bash
   gradle --no-daemon --max-workers=1 :app:assembleDebug
   ```
   *(Uses `-Xmx1024m -XX:+UseG1GC` and `kotlin.compiler.execution.strategy=in-process` already configured in `gradle.properties`.)*

---

## 5. Release Builds & Signing

- Release build config in [app/build.gradle.kts](../app/build.gradle.kts) enforces `isMinifyEnabled = true`, `isShrinkResources = true`, and `isDebuggable = false`.
- Keep all keystores (`*.jks`, `*.keystore`) and `keystore.properties` **out of Git** (excluded by [.gitignore](../.gitignore)).
- Do not enable `fallbackToDestructiveMigration()` in release builds.

---

## 6. Post-Install Verification Checklist

Once built and installed, verify the app against [TEST_PLAN.md](TEST_PLAN.md):
- `FT-01`–`FT-10` (core note/category/search/theme/persistence flows)
- `DB-01`–`DB-12` (schema `1.json`, FK `SET NULL`, Unicode duplicates, race safety)
- `SEC-01`–`SEC-03` (runtime permissions, backup exclusions, Logcat hygiene, release config)
