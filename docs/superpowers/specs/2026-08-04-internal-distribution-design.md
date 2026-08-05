# Phase 3R — Internal distribution (design)

_2026-08-04_

## Why

Sideloading debug APKs is slower to iterate on than installing a real build. This phase gets a
signed release build onto the user's device via Google Play's **internal testing** track,
reproducibly from CI, without doing the full public-launch scope of Phase 8 (#8) — no store
listing, no privacy policy / data-safety form beyond whatever Play Console requires just to
create the app, no closed/production tracks, no monetization.

Phase 8 later reuses everything built here (signing, CI release pipeline) and extends it to
closed → production tracks, ASO, privacy policy, and monetization gating.

## Roadmap placement

Inserted between Phase 3 and Phase 4 in `docs/MASTER_PLAN.md` as **Phase 3R — Internal
distribution**, with its own epic issue and decision-log entry, following the same
phase-has-an-epic-issue convention as every other phase. Phase numbering for 4–10 is untouched.
Named "3R" (R = release/rollout) rather than "3.5" specifically to avoid colliding with Phase
3's own sub-issue numbering, which already uses decimals 3.1–3.5 for its five sub-issues
(#40–#44).

**Exit criteria:** app build installable on the user's device via Play Store internal testing;
release reproducible from a git tag via CI.

## Prerequisites (manual, done by the user before/alongside implementation)

These are steps only the user can perform (account access, secrets) — Claude provides exact
instructions during implementation but does not execute them.

1. **Play Console: create the app entry.** Package `io.github.lespelos.punchtimer` (already
   finalized, see master plan decision log 2026-07-17), default language, free app. Follow Play
   Console's own guided task list for what's mandatory before an internal-testing release can
   roll out — the exact set of gating declarations (app content, target audience, etc.) is a
   small discovery risk, tracked below, not assumed here.
2. **Play App Signing: generate an upload key.** A local keystore via `keytool`, whose
   certificate is registered with Play Console. Google holds the real app-signing key; CI only
   ever handles the upload key. Run on your own machine, never in the repo or a worktree:

   ```bash
   keytool -genkeypair -v \
     -keystore punchtimer-upload.keystore \
     -alias punchtimer-upload \
     -keyalg RSA -keysize 2048 \
     -validity 10000 \
     -storetype PKCS12
   ```

   `-validity 10000` (~27 years) satisfies Google's requirement that the upload key stay valid
   at least 25 years past today. `-storetype PKCS12` is the modern default; PKCS12 keystores
   don't support a separate per-key password from the store password, so when `keytool`
   prompts, use the same password for both. It also interactively prompts for a
   distinguished-name (your name/org/city/country) — any accurate values are fine, they aren't
   security-sensitive. Keep the resulting `punchtimer-upload.keystore` file and its password
   somewhere durable and secure (password manager, encrypted backup): losing it means losing
   the ability to publish updates under this app.

   Export the public certificate and upload it when Play Console prompts you to enroll in Play
   App Signing on the first release:

   ```bash
   keytool -export -rfc \
     -alias punchtimer-upload \
     -keystore punchtimer-upload.keystore \
     -file upload_certificate.pem
   ```
3. **Google Cloud service account for the Play Developer API.** Enable the API, create a
   service account, grant it release-management access to the app under Play Console → Users
   and permissions, download its JSON key.
4. **GitHub repo secrets** (encrypted, never committed): `KEYSTORE_BASE64`,
   `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `PLAY_SERVICE_ACCOUNT_JSON`. Base64-encode
   the keystore for `KEYSTORE_BASE64`:

   ```bash
   base64 -w0 punchtimer-upload.keystore > punchtimer-upload.keystore.base64
   ```

   (macOS: `base64 -i punchtimer-upload.keystore -o punchtimer-upload.keystore.base64`, no
   `-w0`.) `KEY_ALIAS` is `punchtimer-upload`; `KEY_PASSWORD` is the same value as
   `KEYSTORE_PASSWORD` per the PKCS12 constraint above.

## Technical design

### Signing

`app/build.gradle.kts` gains a `release` `signingConfig` that reads keystore path and
passwords from Gradle properties. No defaults are committed — these properties are only ever
populated by CI (decoding secrets to a gitignored temp path at build time), so a local
`assembleRelease`/`bundleRelease` without them fails loudly rather than silently signing with a
throwaway key.

### Versioning

- `versionName` is derived from the git tag that triggered the release (`v0.1.0` → `0.1.0`).
- `versionCode` is derived from `git rev-list --count HEAD` at build time — monotonically
  increasing given this repo's linear `main` history, satisfying Play's requirement that each
  upload have a strictly higher `versionCode` than the last.
- Both are passed as Gradle project properties from CI. `build.gradle.kts`'s current hardcoded
  `versionCode = 1` / `versionName = "0.1.0"` become overridable via those properties, with the
  current hardcoded values kept as the local-build fallback.

### Publishing: Gradle Play Publisher

The [Triple-T `gradle-play-publisher`](https://github.com/Triple-T/gradle-play-publisher) plugin
is added (`gradle/libs.versions.toml` + `app/build.gradle.kts`), configured with:

- `track = "internal"`
- `defaultToAppBundles = true`
- `serviceAccountCredentials` pointing at the path CI writes the decoded service-account JSON to

Publishing becomes a Gradle task: `./gradlew publishBundle`. This keeps the publish step
consistent with how the rest of the project already runs through Gradle, and generalizes
directly to closed/production tracks and staged rollout in Phase 8 (just a track/config change,
not a new tool).

### CI: new release workflow

`.github/workflows/release.yml`, separate from the existing `ci.yml`, triggered **only on tag
push** matching `v*.*.*` (not on every `main` push, not manually dispatchable — every release
traces to a deliberate tag, matching the master plan's existing "tag → signed AAB → internal
track" framing from the Phase 8 decision log).

Steps:

1. `actions/checkout`, `actions/setup-java` (Temurin 21), `gradle/actions/setup-gradle` —
   mirrors `ci.yml`.
2. Decode `KEYSTORE_BASE64` and `PLAY_SERVICE_ACCOUNT_JSON` secrets to temp files; cleaned up
   in an `if: always()` step regardless of outcome.
3. `./gradlew ktlintCheck detekt testDebugUnitTest` — same quality gate as `ci.yml`, re-run
   here as a safety net since a tag could in principle be pushed without going through a
   reviewed PR.
4. `./gradlew bundleRelease` with the derived `versionName`/`versionCode` properties and the
   release signing config.
5. `./gradlew publishBundle` → Play internal testing track.
6. Upload the signed AAB as a workflow artifact for traceability, alongside the Play upload.

## Explicitly out of scope (deferred to Phase 8, epic #8)

- Public store listing content: descriptions, screenshots, ASO, localization.
- Privacy policy document and data-safety form, beyond whatever minimum Play Console requires
  just to create the app entry / roll out to internal testing.
- Closed testing track, the 12-tester/14-day production-access requirement, staged production
  rollout.
- AdMob / Play Billing (Phase 7 hasn't started) — this phase adds no monetization gating.
- In-App Review API trigger.

## Risks

| Risk | Impact | Mitigation |
|---|---|---|
| Exact Play Console "App content" checklist gating internal-testing rollout is unconfirmed (may require more than expected, e.g. a privacy policy URL even for internal-only) | Could block the exit criteria until resolved | Discover during implementation by following Play Console's own guided checklist; record the actual requirements found as a decision-log entry so Phase 8 doesn't rediscover them |
| `versionCode` derived from commit count breaks if `main` history is ever rewritten (rebase/squash-merge changing commit count non-monotonically) | Release upload rejected by Play (non-increasing versionCode) | Accepted for now given this repo's linear-history convention; revisit if that convention ever changes |
