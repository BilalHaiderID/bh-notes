# BH Notes — Build Toolchain Investigation & Solutions

**Task:** `#22` · **Owner:** TechnicalResearcher · **Status:** `COMPLETED` (investigation only — no packages installed, no builds executed)  
**Verified Against:** Host inspection (`2026-12-28`), project config files, and official Android/Kotlin docs.

---

## 1. Research Objective
Investigate the missing local Android build toolchain (`JDK`, `Gradle`, `Android SDK`, `aapt2`, `gradlew`), audit the current CI and Gradle configuration, and recommend the **shortest reliable build-verification path** for **BH Notes**.

---

## 2. Verified Host Environment (Read-Only Check)

| Component | Status | Verified Path / Value |
|---|---|---|
| Architecture | Present | `aarch64` |
| Memory | Tight | `10 GiB` total · **`3.1 GiB` available** (`4.0 GiB` swap, `2.4 GiB` used) |
| `git` | Present | `/data/user/0/ai.antigem/files/usr/bin/git` |
| `gh` (GitHub CLI) | Present | `/data/user/0/ai.antigem/files/usr/bin/gh` |
| `adb` | Present | `/data/user/0/ai.antigem/files/usr/bin/adb` |
| `curl` | Present | `/data/user/0/ai.antigem/files/usr/bin/curl` |
| `java` / `javac` | **MISSING** | `JAVA_HOME` unset |
| `gradle` | **MISSING** | No `gradlew` or `gradle/wrapper/` in project root |
| `kotlinc` | **MISSING** | — |
| `aapt2` | **MISSING** | — |
| `sdkmanager` | **MISSING** | `ANDROID_HOME` unset |

**Important Path Observation:** The host's actual Termux/AntiGem binary prefix is **`/data/user/0/ai.antigem/files/usr/bin/`**, not `/data/data/com.termux/files/usr/bin/`.

---

## 3. Compatibility Verification (Project Config vs. Official Docs)

- **AGP `8.13.0` + Gradle `8.13` + JDK `17` + `compileSdk = 36`:** **Compatible.** Official AGP 8.13 docs confirm Gradle `8.13` is the required/default version, JDK `17` is required, and `compileSdk` up to **API 36** is supported.
- **Kotlin `2.3.20` + KSP `2.3.15` + Room `2.8.5` + Compose BOM `2026.12.00` + DataStore `1.3.0`:** Compatible with the pinned catalog in `gradle/libs.versions.toml`.

### Build Configuration Issues Found (Static Audit)

1. **`app/build.gradle.kts` — Deprecated/risky `kotlinOptions` block (Lines 45–47):**
   - Uses `kotlinOptions { jvmTarget = "17" }`. Under Kotlin `2.3.x`, migrate to the `compilerOptions` DSL:
     ```kotlin
     kotlin {
         compilerOptions {
             jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
         }
     }
     ```
2. **Missing Gradle Wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`):**
   - CI works because `.github/workflows/android-build.yml` runs `gradle/actions/setup-gradle@v4` with `gradle-version: "8.13"` and invokes `gradle` directly.
   - Local Android Studio / CLI builds expect the wrapper; add it once Gradle runs (or generate via `gradle wrapper --gradle-version 8.13` in CI).
3. **`gradle.properties` — Wrong commented `aapt2` path for this host (Line 16):**
   - Currently reads `/data/data/com.termux/files/usr/bin/aapt2`.
   - On this device, the actual prefix is `/data/user/0/ai.antigem/files/usr/bin/aapt2` (verify after installing if Path B is ever chosen).
4. **CI workflow (`.github/workflows/android-build.yml`) improvements:**
   - Currently relies on `ubuntu-latest` having Android SDK 36 preinstalled. Adding explicit `platforms;android-36` / `build-tools;36.0.0` provisioning (e.g., via `sdkmanager`) prevents sudden runner-image drift.
   - `gradle.properties` caps heap at `-Xmx1024m` for Termux safety. On CI (`ubuntu-latest`), pass `-Dorg.gradle.jvmargs=-Xmx3072m` so compilation/R8 doesn't bottleneck or OOM.
   - Add a `release` build check (`:app:assembleRelease` or lint) only after `:app:assembleDebug` and `:app:testDebugUnitTest` pass.
5. **Known Kotlin compile error already flagged by Phase 6 (`#19 C1`):**
   - `BhNotesNavHost.kt:28, 76` references `NoteEditorViewModel.NEW_NOTE_ID` instead of `NoteEditorUiState.Companion.NEW_NOTE_ID`. Fix before running CI build.

---

## 4. Available Build-Verification Solutions

| Option | Pros | Cons | Reliability |
|---|---|---|---|
| **Path A: GitHub Actions CI (`ubuntu-latest` `x86_64`)** *(already configured)* | Zero local installs; `gh` + `git` already present; official `x86_64` Android SDK & `aapt2`; runs `:app:assembleDebug` + `:app:testDebugUnitTest`; uploads APK & Room `1.json` schema artifact. | Requires Boss approval to push to a GitHub repo (external action) and internet access. | **Highest (Recommended)** |
| **Path B: Android Studio (Desktop `x86_64`/`arm64`)** | Full IDE, Compose Previews, emulator/device UI tests (`androidTest`), generates `gradlew`. | Requires transferring project to a desktop machine. | **High** |
| **Path C: Local Termux `aarch64` Toolchain** | Fully offline on-device builds. | Requires explicit Boss approval to install `openjdk-17`, `aapt2`, etc.; official Google build-tools lack `linux-arm64` `aapt2`; Termux `aapt2` can lag behind **API 36** resource formats; only `~3.1 GiB` free RAM (OOM risk even with `-Xmx1024m --no-daemon`). | **Low–Medium** |

---

## 5. Recommended Shortest Reliable Path

1. **Fix Phase 6 code blockers first** (`C1` + `M1`–`M5` / `CA-01`–`CA-06` + `app/build.gradle.kts` `compilerOptions` DSL).
2. **Use Path A (GitHub Actions CI) for build verification:**
   - With Boss's approval (external action), push `projects/BH Notes/` to a private GitHub repo using the already-installed `git` / `gh`.
   - Trigger `.github/workflows/android-build.yml` (`workflow_dispatch` or `push`).
   - Download the verified artifacts: `bh-notes-debug-apk` (`app-debug.apk`) and `bh-notes-room-schemas` (`1.json`).
   - Optionally install the downloaded APK on-device using the already-installed `adb` to run manual smoke checks.
3. **Optional follow-up:** Generate and commit `gradlew` / `gradle/wrapper/` in CI so anyone can also open and build in Android Studio with zero extra setup.

---

## 6. Potential Risks
- **Unverified CI run:** `.github/workflows/android-build.yml` has not executed yet; first run may uncover minor missing imports or Room/KSP warnings.
- **API 36 on runner:** Verify `platforms;android-36` is installed on `ubuntu-latest` during the first workflow run.
- **Instrumented tests (`BhNotesDatabaseTest`, `BhNotesUiTest`):** GitHub Actions runs JVM unit tests (`:app:testDebugUnitTest`) fast; `androidTest` requires an Android emulator or physical device.

---

## 7. Sources
- [Android Gradle Plugin 8.13 Release Notes](https://developer.android.com/build/releases/gradle-plugin)
- [Kotlin KSP Overview](https://kotlinlang.org/docs/ksp-overview.html)
- [Jetpack Compose BOM](https://developer.android.com/develop/ui/compose/bom)
- [AndroidX Room Releases](https://developer.android.com/jetpack/androidx/releases/room)
