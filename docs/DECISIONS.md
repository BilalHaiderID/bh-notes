# BH Notes — Architecture & Policy Decision Log (ADR)

Last updated: 2026-12-28

| ID | Decision | Status | Authority | Rationale |
|---|---|---|---|---|
| `ADR-001` | Offline-first single-module `:app` MVVM + manual DI (`AppContainer`) | APPROVED | SoftwareArchitect | Zero backend needed, lowest RAM/build overhead on Termux aarch64. |
| `ADR-002` | Kotlin `2.3.20` + KSP `2.3.15+` + AGP `8.13.x` + Compose BOM `2026.12.00` + Room `2.8.5` + DataStore `1.3.0` + Nav `2.10.2` + Lifecycle `2.11.1` | APPROVED | TechnicalResearcher / SoftwareArchitect | Stable, verified matrix; avoids `room3` package churn and AGP 9 changes for MVP. |
| `ADR-003` | `updated_at` changes ONLY on `title`/`body` edits (pin, category change/delete leave it untouched) | APPROVED | Product Owner / CodeReviewer / DatabaseEngineer | Preserves true "Last modified" content timestamp semantics. |
| `ADR-004` | Category delete uses `ON DELETE SET NULL` (*Uncategorized*) | APPROVED | Product Owner / SoftwareArchitect / DatabaseEngineer | Prevents accidental note loss. |
| `ADR-005` | `allowBackup="false"` + exclude DB, `-wal`, `-shm`, DataStore `settings` | APPROVED | Product Owner / SecurityEngineer | Protects privacy and prevents mid-write WAL backup corruption. |
| `ADR-006` | Rely on Android sandbox + device FBE (defer SQLCipher) | APPROVED | Product Owner / SecurityEngineer | General-purpose notes MVP; avoids native lib bloat and key-loss risk. |
| `ADR-007` | Escaped SQLite `LIKE ... ESCAPE '\'` for MVP (FTS4 deferred to `Migration(1, 2)`) | APPROVED | Product Owner / DatabaseEngineer | Simple, zero sync overhead; covers MVP search needs. |
| `ADR-008` | Allow screenshots/recents (`FLAG_SECURE` off) | APPROVED | Product Owner / SecurityEngineer | Normal UX for general notes app. |
| `ADR-009` | UTF-8 byte-size validation (`title` ≤ 1 KB, `body` ≤ 512 KB, `category.name` ≤ 50 chars / 200 B) | APPROVED | CodeReviewer / DatabaseEngineer | Prevents SQLite `CursorWindow` (~2 MB) crashes with multi-byte text/emoji. |
| `ADR-010` | Bounded numeric-ID-only in-memory tombstone (`max 256`, `TTL 30 min`) + stale-editor Snackbar & navigate home | APPROVED | BackendDeveloper / CodeReviewer / SecurityEngineer | Blocks deleted-note resurrection while preventing unbounded memory growth. |
| `ADR-011` | Host build blocker tracked: Termux `aarch64` lacks JDK/Gradle/Kotlin/SDK/`aapt2` | OPEN (Phase 4/10) | ProjectManager / TechnicalResearcher | Requires either user-approved local toolchain install (with native `aapt2` override & `-Xmx1024m`) OR external CI/Android Studio build. |
