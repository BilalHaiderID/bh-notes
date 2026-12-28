# BH Notes

> **Status:** Implementation Complete — Build & Runtime Verification Pending (uncompiled/untested pending `ADR-011`).  
> **Platform:** Native Android (`minSdk 24` · `compileSdk/targetSdk 36`)  
> **Stack (pinned):** AGP `8.13.0` · Gradle `8.13` · Kotlin `2.3.20` · KSP `2.3.15` · Jetpack Compose BOM `2026.12.00` (Material 3) · Room `2.8.5` (SQLite) · Preferences DataStore `1.3.0` · Navigation Compose `2.10.2` · Lifecycle `2.11.1` · MVVM (`AppContainer` manual DI)

Offline-first Android notes application built by the DevForce team.

---

## Core Features (MVP Scope)

1. Create notes
2. Edit notes
3. Delete notes with confirmation
4. Search notes (escaped SQLite `LIKE`)
5. Pin important notes
6. Organize notes into categories (`ON DELETE SET NULL` to *Uncategorized*)
7. Dark and light themes (plus System follow — persisted in DataStore)
8. Automatically save changes (debounced + lifecycle flush, race-safe)
9. Display creation and modification dates (`updated_at` changes on title/body edits only)
10. Persist notes across app restarts

---

## Documentation

| Document | Status | Description |
|---|---|---|
| [docs/REQUIREMENTS_SRS.md](docs/REQUIREMENTS_SRS.md) | Available | Phase 1 Requirements Specification (SRS) & layout |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Available | Technical Architecture Document (`P2-01`) |
| [docs/DATABASE_SPEC.md](docs/DATABASE_SPEC.md) | Available | Final Room/SQLite v1 schema, indexes, DAO contract & test matrix |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Available | Architecture & policy decision log (`ADR-001`–`ADR-011`) |
| [docs/TEST_PLAN.md](docs/TEST_PLAN.md) | Available | Acceptance criteria & QA/security test matrix (`UNTESTED`) |
| [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md) | Available | Build/RAM feasibility & Phase 4–5 implementation sequence |
| [docs/BUILD_SOLUTIONS.md](docs/BUILD_SOLUTIONS.md) | Available | Toolchain investigation & shortest verified build path (`CI`) |
| [docs/CODE_REVIEW_P6.md](docs/CODE_REVIEW_P6.md) | Available | Phase 6 independent code review (19 UI files) |
| [docs/CONTRACT_AUDIT.md](docs/CONTRACT_AUDIT.md) | Available | Phase 6 repo/ViewModel contract & race audit |
| [docs/SECURITY_REVIEW_P7.md](docs/SECURITY_REVIEW_P7.md) | Available | Phase 7 static security review (`NOT runtime verified`) |
| [docs/INSTALLATION.md](docs/INSTALLATION.md) | Available | Build & setup guide (GitHub Actions CI, Android Studio, Termux) |
| [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) | Available | Common build, Room/DataStore & runtime troubleshooting |
| [CHANGELOG.md](CHANGELOG.md) | Available | Release history & change log |
| [docs/TASK_BOARD.md](docs/TASK_BOARD.md) | Available | Phase & task tracker |

---

## Known Blocker

- **Build & runtime verification (`ADR-011`):** The current Termux/AntiGem `aarch64` host does not have JDK 17+, Gradle, Kotlin compiler, Android SDK, or `aapt2` installed. Zero builds, KSP `1.json` exports, unit/UI tests, or runtime security checks have executed locally. See [docs/INSTALLATION.md](docs/INSTALLATION.md) for the recommended **GitHub Actions CI** path (requires Product Owner approval before pushing externally).

---

*APK download links and verified test results will be added after Phase 10 (Build & Delivery).*
