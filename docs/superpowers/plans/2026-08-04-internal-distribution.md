# Phase 3R — Internal Distribution Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Get a signed release build of PunchTimer onto the user's device via Google Play's internal testing track, reproducibly from a git tag via CI — without doing Phase 8's full public-launch scope.

**Architecture:** `app/build.gradle.kts` gains a `release` signing config and CI-overridable version properties (both fed by Gradle project properties, never hardcoded secrets). The Triple-T `gradle-play-publisher` plugin adds a `publishBundle` Gradle task that uploads to Play's internal track using a service-account JSON key. A new `.github/workflows/release.yml`, triggered only on `v*.*.*` tag pushes, decodes secrets, re-runs the existing quality gate, builds the signed AAB, and publishes it.

**Tech Stack:** Kotlin DSL Gradle build (AGP 9.3.1), `com.github.triplet.play` (Gradle Play Publisher) plugin, GitHub Actions.

## Global Constraints

- English everywhere: code, comments, docs, commits, issues (CLAUDE.md).
- Conventional Commits (`feat:`, `docs:`, `chore:`, …) (CLAUDE.md).
- No secrets ever committed — keystores and service-account JSON only ever exist as GitHub encrypted secrets, decoded to CI temp paths, never written into the repo (spec, "Signing").
- Application ID stays `io.github.lespelos.punchtimer` (decision log, 2026-07-17) — unchanged by this work.
- Toolchain stays pinned as currently set in `gradle/libs.versions.toml` (AGP 9.3.1, Kotlin 2.4.10, etc.) — this work only adds one new plugin entry, does not touch existing pins.
- This dev machine has 4 GB RAM — do not raise Gradle heap settings in `gradle.properties`; give first builds a 600000 ms timeout (CLAUDE.md).
- `./gradlew ktlintCheck detekt` and `./gradlew testDebugUnitTest` must stay green throughout (CLAUDE.md, "CI must pass before merge").
- Naming: the new phase is **"Phase 3R"**, not "Phase 3.5" — Phase 3's own sub-issues (#40–#44) already use decimals 3.1–3.5, so "3.5" would collide (spec, "Roadmap placement").

---

### Task 1: Create the Phase 3R epic issue and update MASTER_PLAN.md

**Files:**
- Modify: `docs/MASTER_PLAN.md` (header line 6, roadmap section between the Phase 3 and Phase 4 entries ~line 86, decision log table ~line 185)

**Interfaces:**
- Produces: the epic issue number (referenced by later tasks' commit messages only, not by code)

- [ ] **Step 1: Create the GitHub epic issue**

```bash
gh issue create --repo lespelos/punch-timer \
  --title "Epic — Phase 3R: Internal distribution" \
  --label epic \
  --body "$(cat <<'EOF'
Part of the roadmap in [`docs/MASTER_PLAN.md`](../blob/main/docs/MASTER_PLAN.md) — read the current phase status there before starting. Break this epic into a task checklist in this issue when work begins.

## Goal
🎯 Install real signed builds via Google Play internal testing, instead of sideloading.

## Scope
- Signing config (Play App Signing upload key) in `app/build.gradle.kts`
- Play Console: app entry + internal testing track (manual, done by the user — see design spec)
- Gradle Play Publisher plugin wired to the internal track
- CI release pipeline: git tag push → signed AAB → Play internal track (`.github/workflows/release.yml`)
- No store listing, privacy policy, ASO, or monetization — those stay in Phase 8 (#8)

## Exit criteria
- [ ] Build installable on a device via Play Store internal testing
- [ ] Release reproducible from a git tag via CI

Design: `docs/superpowers/specs/2026-08-04-internal-distribution-design.md`
EOF
)"
```

Note the issue number printed in the output (referred to as `<ISSUE_NUM>` below).

- [ ] **Step 2: Update the "Current phase" line**

In `docs/MASTER_PLAN.md`, replace:

```markdown
**Current phase: Phase 3 — MVP UI & integration**
_Last updated: 2026-08-03_
```

with:

```markdown
**Current phase: Phase 3R — Internal distribution** _(Phase 3 epic #3 paused with #44 remaining; resumes after Phase 3R)_
_Last updated: 2026-08-04_
```

- [ ] **Step 3: Insert the Phase 3R roadmap entry**

Between the Phase 3 entry and the Phase 4 entry (i.e. right after the line `**Exit:** sideloaded APK used for a real training session; music pauses/resumes/ducks per settings.` and before `### Phase 4 — Robustness & polish...`), insert:

```markdown

### Phase 3R — Internal distribution ⬜ — [#<ISSUE_NUM>](https://github.com/lespelos/punch-timer/issues/<ISSUE_NUM>)
Signing config (Play App Signing upload key), Play Console app entry, Gradle Play Publisher plugin, CI release pipeline (`release.yml`, tag push → signed AAB → Play internal testing track). No store listing, privacy policy, ASO, or monetization — those stay in Phase 8.
**Exit:** build installable on a device via Play Store internal testing; release reproducible from a git tag via CI.
```

(Replace `<ISSUE_NUM>` with the real number from Step 1.)

- [ ] **Step 4: Add a decision log entry**

At the end of the decision log table (section 7, after the 2026-08-03 `TimerViewModelTest` row), add:

```markdown
| 2026-08-04 | Inserted Phase 3R — Internal distribution between Phase 3 and Phase 4 (design: `docs/superpowers/specs/2026-08-04-internal-distribution-design.md`): pulls forward a minimal slice of Phase 8's scope (signing, Play Console app, CI release pipeline) so real builds can be installed via Play Store internal testing instead of sideloading, without Phase 8's full public-launch scope (store listing, privacy policy, ASO, monetization). Named "3R" rather than "3.5" to avoid colliding with Phase 3's own sub-issue decimal numbering (#40–#44, "Phase 3.1"–"Phase 3.5"). Phase 3 epic #3 stays open (#44 remaining) and resumes after this phase. Phase 8 (#8) reuses this phase's signing/CI infrastructure later. |
```

- [ ] **Step 5: Commit**

```bash
git add docs/MASTER_PLAN.md
git commit -m "docs: add Phase 3R (internal distribution) to the roadmap"
```

---

### Task 2: Signing config and CI-overridable versioning in app/build.gradle.kts

**Files:**
- Modify: `app/build.gradle.kts:11-27` (the `android { defaultConfig {...} }` block)

**Interfaces:**
- Produces: Gradle project properties consumed by CI (Task 4): `releaseStoreFile`, `releaseStorePassword`, `releaseKeyAlias`, `releaseKeyPassword`, `releaseVersionName`, `releaseVersionCode`. A `release` `signingConfig` and `release` `buildType` wired together.

- [ ] **Step 1: Add the signing config and wire version properties**

In `app/build.gradle.kts`, replace:

```kotlin
    defaultConfig {
        applicationId = "io.github.lespelos.punchtimer"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
```

with:

```kotlin
    defaultConfig {
        applicationId = "io.github.lespelos.punchtimer"
        minSdk = 26
        targetSdk = 35
        versionCode = (findProperty("releaseVersionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("releaseVersionName") as String?) ?: "0.1.0"
    }

    signingConfigs {
        create("release") {
            val storeFilePath = findProperty("releaseStoreFile") as String?
            if (storeFilePath != null) {
                storeFile = file(storeFilePath)
                storePassword = findProperty("releaseStorePassword") as String?
                keyAlias = findProperty("releaseKeyAlias") as String?
                keyPassword = findProperty("releaseKeyPassword") as String?
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
        }
    }
```

This keeps local `assembleDebug`/`testDebugUnitTest` (no properties needed) working exactly as before; `assembleRelease`/`bundleRelease` without the `release*` properties will fail at the signing step rather than silently using no/debug signing.

- [ ] **Step 2: Verify debug build is unaffected**

```bash
./gradlew assembleDebug
```
(timeout: 600000 ms)

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Verify a release build fails loudly without signing properties**

```bash
./gradlew assembleRelease
```
(timeout: 600000 ms)

Expected: **FAILS** (signing config `release` is missing a store file) — this is the desired behavior, confirming no committed/default key is ever used.

- [ ] **Step 4: Generate a throwaway local keystore for the positive test**

```bash
mkdir -p /tmp/claude-1000/-home-eric-punch-timer/3bcb9e54-ddfc-4fcc-a6ce-bfed6e77f5bc/scratchpad
keytool -genkeypair -v \
  -keystore /tmp/claude-1000/-home-eric-punch-timer/3bcb9e54-ddfc-4fcc-a6ce-bfed6e77f5bc/scratchpad/test-release.keystore \
  -alias testkey -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass testpass123 -keypass testpass123 \
  -dname "CN=Test, OU=Test, O=Test, L=Test, S=Test, C=US"
```

- [ ] **Step 5: Verify a release build succeeds with signing properties supplied**

```bash
./gradlew assembleRelease \
  -PreleaseStoreFile=/tmp/claude-1000/-home-eric-punch-timer/3bcb9e54-ddfc-4fcc-a6ce-bfed6e77f5bc/scratchpad/test-release.keystore \
  -PreleaseStorePassword=testpass123 \
  -PreleaseKeyAlias=testkey \
  -PreleaseKeyPassword=testpass123 \
  -PreleaseVersionName=0.1.1-test \
  -PreleaseVersionCode=99
```
(timeout: 600000 ms)

Expected: `BUILD SUCCESSFUL`, and `app/build/outputs/apk/release/app-release.apk` exists.

- [ ] **Step 6: Clean up the throwaway keystore**

```bash
rm -f /tmp/claude-1000/-home-eric-punch-timer/3bcb9e54-ddfc-4fcc-a6ce-bfed6e77f5bc/scratchpad/test-release.keystore
```

- [ ] **Step 7: Commit**

```bash
git add app/build.gradle.kts
git commit -m "feat: add release signing config and CI-overridable versioning"
```

---

### Task 3: Gradle Play Publisher plugin

**Files:**
- Modify: `gradle/libs.versions.toml` (`[versions]` and `[plugins]` sections)
- Modify: `app/build.gradle.kts` (`plugins {}` block and a new top-level `play {}` block)
- Modify: `.gitignore`

**Interfaces:**
- Consumes: `release` `buildType`/`signingConfig` from Task 2 (the plugin publishes whatever `bundleRelease` produces).
- Produces: `publishBundle` Gradle task (consumed by Task 4's `release.yml`); the Gradle project property `playServiceAccountFile` (consumed by Task 4).

- [ ] **Step 1: Add the plugin version and alias to the version catalog**

In `gradle/libs.versions.toml`, in `[versions]`, add (alphabetically near the other plugin versions):

```toml
gradlePlayPublisher = "3.12.1"
```

In `[plugins]`, add:

```toml
gradle-play-publisher = { id = "com.github.triplet.play", version.ref = "gradlePlayPublisher" }
```

- [ ] **Step 2: Apply the plugin and configure the internal track**

In `app/build.gradle.kts`, add to the top `plugins { }` block (alongside the existing `alias(libs.plugins.detekt)` etc.):

```kotlin
    alias(libs.plugins.gradle.play.publisher)
```

Then, after the closing brace of the `android { }` block (before the `kotlin { }` block), add:

```kotlin

play {
    serviceAccountCredentials.set(
        file(findProperty("playServiceAccountFile") as? String ?: "play-service-account.json"),
    )
    track.set("internal")
    defaultToAppBundles.set(true)
}
```

- [ ] **Step 3: Ignore a stray local service-account file**

In `.gitignore`, add (near the other `*.keystore`/`*.jks` lines):

```
play-service-account.json
```

- [ ] **Step 4: Verify the plugin resolves and registers its tasks**

```bash
./gradlew tasks --all
```
(timeout: 600000 ms)

Expected: `BUILD SUCCESSFUL`, and the output includes a `publishBundle` task (and variant-specific `publishReleaseBundle`). This succeeds without real Play credentials — task registration doesn't validate the service-account file.

If the pinned `gradlePlayPublisher` version fails to resolve, check the latest 3.x release at https://plugins.gradle.org/plugin/com.github.triplet.play and update the version in `gradle/libs.versions.toml` accordingly, then re-run this step.

- [ ] **Step 5: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts .gitignore
git commit -m "feat: add Gradle Play Publisher plugin for the internal track"
```

---

### Task 4: Release CI workflow

**Files:**
- Create: `.github/workflows/release.yml`

**Interfaces:**
- Consumes: `publishBundle` task and `-Prelease*`/`-PplayServiceAccountFile` properties from Tasks 2–3; GitHub repo secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `PLAY_SERVICE_ACCOUNT_JSON` (created manually by the user per the design spec's prerequisites — not by this task).

- [ ] **Step 1: Write the workflow**

Create `.github/workflows/release.yml`:

```yaml
name: Release

on:
  push:
    tags:
      - "v*.*.*"

concurrency:
  group: release-${{ github.ref }}
  cancel-in-progress: false

jobs:
  release:
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      - uses: actions/checkout@v7

      - uses: actions/setup-java@v5
        with:
          distribution: temurin
          java-version: 21

      - uses: gradle/actions/setup-gradle@v6

      - name: Derive version from tag
        id: version
        run: |
          TAG="${GITHUB_REF#refs/tags/v}"
          echo "name=$TAG" >> "$GITHUB_OUTPUT"
          echo "code=$(git rev-list --count HEAD)" >> "$GITHUB_OUTPUT"

      - name: Decode signing keystore
        run: echo "${{ secrets.KEYSTORE_BASE64 }}" | base64 --decode > "$RUNNER_TEMP/release.keystore"

      - name: Decode Play service account key
        run: echo '${{ secrets.PLAY_SERVICE_ACCOUNT_JSON }}' > "$RUNNER_TEMP/play-service-account.json"

      - name: Static analysis
        run: ./gradlew ktlintCheck detekt

      - name: Unit tests
        run: ./gradlew testDebugUnitTest

      - name: Build signed bundle
        run: |
          ./gradlew bundleRelease \
            -PreleaseStoreFile="$RUNNER_TEMP/release.keystore" \
            -PreleaseStorePassword="${{ secrets.KEYSTORE_PASSWORD }}" \
            -PreleaseKeyAlias="${{ secrets.KEY_ALIAS }}" \
            -PreleaseKeyPassword="${{ secrets.KEY_PASSWORD }}" \
            -PreleaseVersionName="${{ steps.version.outputs.name }}" \
            -PreleaseVersionCode="${{ steps.version.outputs.code }}"

      - name: Upload signed AAB artifact
        uses: actions/upload-artifact@v7
        with:
          name: punchtimer-release-${{ steps.version.outputs.name }}
          path: app/build/outputs/bundle/release/app-release.aab
          retention-days: 30

      - name: Publish to Play internal track
        run: |
          ./gradlew publishBundle \
            -PreleaseStoreFile="$RUNNER_TEMP/release.keystore" \
            -PreleaseStorePassword="${{ secrets.KEYSTORE_PASSWORD }}" \
            -PreleaseKeyAlias="${{ secrets.KEY_ALIAS }}" \
            -PreleaseKeyPassword="${{ secrets.KEY_PASSWORD }}" \
            -PreleaseVersionName="${{ steps.version.outputs.name }}" \
            -PreleaseVersionCode="${{ steps.version.outputs.code }}" \
            -PplayServiceAccountFile="$RUNNER_TEMP/play-service-account.json"

      - name: Clean up decoded secrets
        if: always()
        run: rm -f "$RUNNER_TEMP/release.keystore" "$RUNNER_TEMP/play-service-account.json"
```

- [ ] **Step 2: Validate YAML syntax**

```bash
python3 -c "import yaml; yaml.safe_load(open('.github/workflows/release.yml')); print('valid')"
```

Expected: `valid`. (If `pyyaml` isn't installed, run `pip install --user pyyaml` first — this is a one-off local check, not a project dependency.)

- [ ] **Step 3: Commit**

```bash
git add .github/workflows/release.yml
git commit -m "ci: add release pipeline (tag push -> signed AAB -> Play internal track)"
```

**Note for the user (not an automated step):** this workflow cannot run end-to-end until the GitHub secrets listed in "Interfaces" above exist, which requires completing the prerequisites in `docs/superpowers/specs/2026-08-04-internal-distribution-design.md` (Play Console app entry, upload keystore, GCP service account). Once those secrets are set, pushing a tag like `v0.1.1` triggers the first real internal-track publish.

---

## Self-Review Notes

- **Spec coverage:** prerequisites (documented, not automated — correctly out of this plan's task list per the design), signing config ✅ Task 2, versioning ✅ Task 2, Gradle Play Publisher ✅ Task 3, release.yml ✅ Task 4, roadmap/decision-log/epic issue ✅ Task 1, out-of-scope items (store listing, privacy policy, ASO, monetization) — correctly absent from all tasks.
- **Placeholder scan:** no TBD/TODO; the one open variable (`<ISSUE_NUM>`) is a real runtime value produced by Task 1 Step 1 and consumed within the same task, not a deferred placeholder.
- **Type/name consistency:** Gradle property names (`releaseStoreFile`, `releaseStorePassword`, `releaseKeyAlias`, `releaseKeyPassword`, `releaseVersionName`, `releaseVersionCode`, `playServiceAccountFile`) are identical between Task 2/3 (producers) and Task 4 (consumer). Task names (`bundleRelease`, `publishBundle`) match AGP/plugin conventions and are used consistently.
