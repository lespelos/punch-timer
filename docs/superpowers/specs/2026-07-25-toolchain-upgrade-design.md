# Android toolchain upgrade (AGP 9 / Kotlin 2.4.10 / KSP standalone) — design spec

**Branch:** new branch off `main` (not yet created)
**Date:** 2026-07-25

## Goal

Clear the entire pending Renovate backlog (issue #20's Dependency Dashboard) in one coordinated upgrade, rather than staying pinned to increasingly old versions. Reverses the 2026-07-19 decision-log call that deferred this as "out of scope mid-Phase-2" — done now by explicit request.

## Context

Renovate PR #28 (Kotlin → 2.4.10) failed CI: KSP 2.0.21-1.0.27 is too old for Kotlin 2.4.10, and KSP fully dropped its `<kotlin>-<ksp>` compound-version scheme after the `2.2.21-2.0.5` release — every release since is standalone semver requiring AGP 9.0+. Investigating further (issue #20 + PRs #29/#31), nearly every other pending update cascades into the same wall: `androidx.activity:activity-compose` 1.13.0 and `androidx.core:core-ktx` 1.19.0 both fail `checkDebugAarMetadata` because they require `compileSdk 36`, and the project is pinned at 35. So this isn't several independent bumps — it's one coordinated toolchain jump that unblocks everything else.

Current pins (`gradle/libs.versions.toml`, `app/build.gradle.kts`, `gradle/wrapper/gradle-wrapper.properties`):

| Package | Current |
|---|---|
| `compileSdk` / `targetSdk` / `minSdk` | 35 / 35 / 26 |
| `com.android.application` (AGP) | 8.13.2 |
| Gradle wrapper | 8.14.5 |
| `org.jetbrains.kotlin.android` / `.plugin.compose` | 2.0.21 |
| `com.google.devtools.ksp` | 2.0.21-1.0.27 |
| `org.jlleitschuh.gradle.ktlint` | 12.3.0 |
| `androidx.compose:compose-bom` | 2024.12.01 |
| `androidx.activity:activity-compose` | 1.9.3 |
| `androidx.core:core-ktx` | 1.15.0 |
| `androidx.lifecycle:lifecycle-runtime-ktx` | 2.8.7 |
| `com.google.dagger:hilt-*` (3 artifacts) | 2.52 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-*` | 1.9.0 |

Local build machine has 2 GB RAM (no Gradle heap changes, per `CLAUDE.md`) and only Android SDK platform 35 / build-tools up to 35.0.0 installed under `/opt/android-sdk` — platform 36 and matching build-tools aren't present yet. `sdkmanager` is available and has network access to Google's SDK repository, confirmed reachable.

## Changes

### 1. Install Android SDK platform 36

`sdkmanager "platforms;android-36" "build-tools;36.0.0"` (or latest available 36.x build-tools) under `/opt/android-sdk`, before attempting a local build.

### 2. Version-catalog bumps (`gradle/libs.versions.toml`, `app/build.gradle.kts`, `gradle/wrapper/gradle-wrapper.properties`)

| Package | New |
|---|---|
| `compileSdk` | 36 (`targetSdk` stays 35, `minSdk` stays 26) |
| `com.android.application` (AGP) | 9.3.1 |
| Gradle wrapper | 9.6.1 |
| `org.jetbrains.kotlin.android` / `.plugin.compose` | 2.4.10 |
| `com.google.devtools.ksp` | 2.3.10 (standalone format) |
| `org.jlleitschuh.gradle.ktlint` | 14.2.0 |
| `androidx.compose:compose-bom` | 2026.06.01 |
| `androidx.activity:activity-compose` | 1.13.0 |
| `androidx.core:core-ktx` | 1.19.0 |
| `androidx.lifecycle:lifecycle-runtime-ktx` | 2.11.0 |
| `com.google.dagger:hilt-*` (3 artifacts) | 2.60.1 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-*` | 1.11.0 |

`detekt` (1.23.8) and `junit` (4.13.2) aren't flagged by Renovate and stay pinned — but detekt's bundled Kotlin-compiler dependency against Kotlin 2.4.10's K2 compiler is unverified until the build actually runs; may need a detekt bump discovered during testing (not planned upfront, since there's no signal yet that it's needed).

`targetSdk` intentionally stays at 35 — bumping it opts into new Android 16 runtime behavior, which is store-readiness work naturally belonging to Phase 8, not a dependency-upgrade task. `minSdk` is unaffected.

### 3. `app/build.gradle.kts` / build-script fixes (scope TBD by testing)

AGP 8→9 is a major jump with further legacy Variant API removal. Expect this may require changes beyond version bumps (e.g. plugin application syntax, KSP configuration hooks). Actual diff determined by iterating on build failures — not fully known upfront.

### 4. Renovate config cleanup (`.github/renovate.json`)

Remove the `com.google.devtools.ksp` `allowedVersions` packageRule (compound-format-only regex, added 2026-07-19). It's now factually wrong — we're deliberately moving to standalone-format KSP — and would silently block all future KSP updates if left in place.

No new cap is added for the Kotlin plugins (intentionally unpinning them from 2.0.21).

### 5. Superseded PR/issue cleanup

Close as superseded, each with a one-line comment pointing at the new PR:
- #29 (`activity-compose` → 1.13.0) — folded into this bump.
- #30 (Kotlin ≤2.0.21 guard) — reverses the premise of this work.
- #31 (`core-ktx` → 1.19.0) — folded into this bump.

(#22 and #28 stay closed as-is — historical record of the incompatibility that led here.)

### 6. Master-plan bookkeeping (`docs/MASTER_PLAN.md`, same PR)

- Dated 2026-07-25 decision-log entry: toolchain upgraded to AGP 9.3.1 / Kotlin 2.4.10 / KSP 2.3.10 (standalone) / Gradle 9.6.1 / ktlint 14.2.0 / Compose BOM 2026.06.01 / compileSdk 36, reversing the 2026-07-19 deferral — done now by explicit request rather than waiting for a dedicated phase. Note `targetSdk` intentionally stays 35.
- Remove the "Toolchain upgrade to AGP 9.0+…" line from the ideas backlog (§5) — superseded, it's done.

## Verification plan

1. `./gradlew assembleDebug` — first build after platform/AGP/Gradle jump; 600000ms timeout per `CLAUDE.md`, no Gradle heap changes.
2. `./gradlew testDebugUnitTest`
3. `./gradlew ktlintCheck detekt`
4. Fix whatever breaks (deprecated APIs, lint rule/config drift, K2-related detekt issues, Hilt/KSP codegen changes) — one issue at a time, re-running the relevant command after each fix.
5. Push branch, open PR, watch CI green.
6. Stop — leave for user review/merge, no auto-merge.

## Risks

- **detekt/K2 compatibility** unverified until built; may need a version bump not currently flagged by Renovate (exact pin, not a range).
- **Compose BOM 2026.06.01** is a ~1.5 year jump from 2024.12.01; possible Material3 API surface changes in existing `MainActivity`/UI code.
- **AGP 8→9** major jump; build-script changes beyond version numbers may be required, scope unknown until attempted.
- **First build under new toolchain** on a 2 GB RAM machine may be slow — existing 600000ms timeout guidance applies, no heap-size changes.

## Out of scope

- GitHub Actions version bumps (`actions/checkout`→v7, `actions/setup-java`→v5, `actions/upload-artifact`→v7, `gradle/actions`→v6) — unrelated to the Android toolchain, handled as a separate follow-up.
- `targetSdk` bump to 36 — deferred to Phase 8 store-readiness work.
- Merging the resulting PR — separate, explicit user decision after CI is green.
