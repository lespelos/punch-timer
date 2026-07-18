# Renovate configuration — design spec

**Branch:** `renovate/configure` (onboarding PR [#17](https://github.com/lespelos/punch-timer/pull/17))
**Date:** 2026-07-18

## Goal

Finish configuring Renovate before merging its onboarding PR, so that once active it: (1) doesn't flood CI or the free GitHub Actions artifact-storage quota, and (2) automerges low-risk dependency updates without requiring a human to click merge on every patch/minor bump.

## Context

`renovate.json` currently only extends `config:recommended` — no throttling or automerge configured. The onboarding PR (#17) reports 19 pending PRs once merged, including several major-version bumps (Gradle 9, AGP 9, ktlint 14, `actions/upload-artifact` v7, `compose-bom` 2026). `ci.yml` runs on every `pull_request` and on `push` to `main`, uploading two artifacts each run (debug APK, and failure reports) with GitHub's default 90-day retention — the repo is private and on GitHub's free plan, so every Renovate PR run consumes storage quota for 90 days by default.

The repo is also on GitHub's free plan for a private repo: branch protection / required status checks are unavailable (`GET .../branches/main/protection` → 403 "Upgrade to GitHub Pro"), and the repo's native "Allow auto-merge" setting is off. This rules out GitHub-native automerge as a safe gate on CI.

## Changes

### 1. CI artifact retention (`.github/workflows/ci.yml`)

Add `retention-days` to both `actions/upload-artifact` steps, set per trigger:
- `pull_request` runs (includes every Renovate PR): **3 days**.
- `push` to `main`: **30 days**.

Implemented via `retention-days: ${{ github.event_name == 'pull_request' && 3 || 30 }}` on each step. No change to what gets uploaded or when — only how long it's kept.

### 2. PR throttling (`renovate.json`)

```json
"prConcurrentLimit": 2,
"prHourlyLimit": 1
```

At most 2 open Renovate PRs at once; at most 1 new PR opened per hour. Slower than Renovate's own defaults (10 concurrent / 2 per hour) — deliberately conservative for a low-traffic solo repo. This will visibly slow how fast the current 19-PR backlog drains after the onboarding PR is merged.

### 3. Automerge for safe updates (`renovate.json`)

```json
"packageRules": [
  {
    "matchUpdateTypes": ["minor", "patch"],
    "automerge": true
  }
]
```

- "Safe" = minor or patch version bump, on any manager (Gradle deps, Gradle wrapper, GitHub Actions). Major bumps are excluded by omission (Renovate's default `automerge: false` applies), so they always need manual review — this covers all the major bumps currently listed in the onboarding PR.
- `"platformAutomerge": false` at the top level of `renovate.json`: forces Renovate to merge PRs itself by polling the GitHub Checks API for the `ci.yml` result, rather than delegating to GitHub's native auto-merge button. This sidesteps the missing branch-protection/required-status-checks feature on this plan — Renovate still won't merge until `ci.yml` reports success on the PR.

## Resulting `renovate.json`

```json
{
  "$schema": "https://docs.renovatebot.com/renovate-schema.json",
  "extends": ["config:recommended"],
  "prConcurrentLimit": 2,
  "prHourlyLimit": 1,
  "platformAutomerge": false,
  "packageRules": [
    {
      "matchUpdateTypes": ["minor", "patch"],
      "automerge": true
    }
  ]
}
```

## Out of scope

- Enabling GitHub branch protection / required status checks — unavailable on this plan for a private repo (would need GitHub Pro or making the repo public).
- Grouping rules, package-specific scheduling, or Dependency Dashboard customization — left at `config:recommended` defaults.
- Merging the onboarding PR (#17) itself — a separate, explicit user decision after this config lands.
