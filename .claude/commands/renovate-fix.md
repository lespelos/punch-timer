---
description: Diagnose and resolve a failing Renovate PR — fix in place if in-scope, or close + guard against recurrence if the update is genuinely incompatible
argument-hint: [pr-number]
---

Use the superpowers:systematic-debugging skill to investigate a failing Renovate PR: `$ARGUMENTS` (if empty, find it — `gh pr list --search "author:app/renovate" --json number,title,statusCheckRollup` and pick the one with a failing check).

## Investigate (Phase 1 — root cause, not symptoms)

1. `gh pr view <n>` for the dependency/version bump, then `gh run view <run-id> --log-failed` for the actual CI failure.
2. Read the error completely. Version-bump breakage is almost always one of:
   - The new version needs a newer peer dependency (AGP/Kotlin/Gradle/etc.) than the project is pinned to.
   - The dependency changed its versioning scheme entirely (e.g. dropped a compound `<a>-<b>` format for standalone semver) — a signal Renovate may be miscomparing versions across an incompatible boundary.
   - A genuine breaking change in the new version's API.
3. If needed, check current pins in `gradle/libs.versions.toml` (or the equivalent manifest) and cross-reference the failing library's release notes / changelog for the actual minimum peer requirement — use WebSearch if this is past your knowledge cutoff.
4. Check `docs/MASTER_PLAN.md`'s decision log for why current versions are pinned — don't casually bump something the log says was pinned on purpose.

## Decide scope

- **In-scope fix** (e.g. a small source change accommodates the new version, or the failure is unrelated to the bump and pre-existing): fix it directly on the Renovate branch, verify CI, leave the PR open for the user to merge. Do not merge it yourself.
- **Genuinely incompatible** (needs a coordinated multi-dependency upgrade, or is out of scope for the current phase per `docs/MASTER_PLAN.md`'s "Current phase" line): do NOT try to force it green. Instead:
  1. `gh pr close <n>` with a comment explaining the root cause in one or two sentences.
  2. On a **new branch off `main`** (never commit config changes onto Renovate's own branch — it manages that branch and will reset it), add a Renovate `packageRule` (in `.github/renovate.json` or the project's Renovate config) that stops this specific class of update from being proposed again until the team is ready — e.g. `matchPackageNames` + `allowedVersions` regex pinned to the compatible version format/range.
  3. Add a dated entry to `docs/MASTER_PLAN.md`'s decision log explaining what broke, why, and what the guard does. If the eventual fix is a real future task (e.g. "upgrade toolchain to AGP 9"), add it to the ideas backlog too.
  4. Open a PR for that guard/decision-log change, confirm CI is green, and stop — leave it for the user to merge. Never auto-merge.

Follow the master-plan update protocol: the decision-log entry ships in the same PR as the config change, not as a separate follow-up.
