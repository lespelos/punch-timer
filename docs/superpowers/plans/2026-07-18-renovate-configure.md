# Renovate Configuration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Finish configuring Renovate on `renovate/configure` — throttle PR volume, automerge safe (minor/patch) updates via Renovate's own check-polling merge (not GitHub-native automerge, which this plan's repo/plan tier can't support), and shorten CI artifact retention so Renovate's PR churn doesn't burn GitHub Actions storage quota.

**Architecture:** Two independent, additive config edits — no application code involved. `renovate.json` gains throttling + automerge keys. `ci.yml` gains a per-trigger `retention-days` expression on its two existing `upload-artifact` steps. Each is reviewable and testable on its own.

**Tech Stack:** Renovate JSON config (schema: `docs.renovatebot.com/renovate-schema.json`), GitHub Actions YAML.

## Global Constraints

- `prConcurrentLimit: 2`, `prHourlyLimit: 1` (spec §2) — exact values, not Renovate's defaults.
- Automerge applies only to `matchUpdateTypes: ["minor", "patch"]`; major bumps must remain manual (spec §3).
- `platformAutomerge: false` at top level of `renovate.json` — required so Renovate polls CI checks itself instead of relying on GitHub-native auto-merge, which this repo's plan doesn't support (spec §3, Context).
- `retention-days` on both `upload-artifact` steps in `ci.yml`: `3` for `pull_request`-triggered runs, `30` for `push`-triggered runs, via `${{ github.event_name == 'pull_request' && 3 || 30 }}` (spec §1). No other change to those steps (name, path, upload conditions unchanged).
- Conventional Commits, English only (CLAUDE.md).

---

### Task 1: Renovate throttling + automerge policy

**Files:**
- Modify: `renovate.json` (currently 5 lines, whole file)

**Interfaces:**
- Produces: the final `renovate.json` used by the Renovate onboarding PR (#17) — no other task depends on its runtime values, but Task 2 must not conflict with it (different file).

- [ ] **Step 1: Edit `renovate.json` to its target contents**

Replace the full file contents with:

```json
{
  "$schema": "https://docs.renovatebot.com/renovate-schema.json",
  "extends": [
    "config:recommended"
  ],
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

- [ ] **Step 2: Validate JSON syntax**

Run: `jq empty renovate.json && echo VALID`
Expected: `VALID` printed, no parse error.

- [ ] **Step 3: Validate keys and values by manual diff against the spec**

Run: `jq '{prConcurrentLimit, prHourlyLimit, platformAutomerge, packageRules}' renovate.json`
Expected output (exact):

```json
{
  "prConcurrentLimit": 2,
  "prHourlyLimit": 1,
  "platformAutomerge": false,
  "packageRules": [
    {
      "matchUpdateTypes": [
        "minor",
        "patch"
      ],
      "automerge": true
    }
  ]
}
```

- [ ] **Step 4: Commit**

```bash
git add renovate.json
git commit -m "chore: throttle Renovate PR volume and automerge safe updates"
```

---

### Task 2: CI artifact retention by trigger

**Files:**
- Modify: `.github/workflows/ci.yml:35-46` (the two `actions/upload-artifact@v4` steps)

**Interfaces:**
- Consumes: nothing from Task 1.
- Produces: nothing consumed by later tasks — this is the last task in the plan.

- [ ] **Step 1: Add `retention-days` to the "Upload debug APK" step**

In `.github/workflows/ci.yml`, replace:

```yaml
      - name: Upload debug APK
        uses: actions/upload-artifact@v4
        with:
          name: punchtimer-debug
          path: app/build/outputs/apk/debug/app-debug.apk
```

with:

```yaml
      - name: Upload debug APK
        uses: actions/upload-artifact@v4
        with:
          name: punchtimer-debug
          path: app/build/outputs/apk/debug/app-debug.apk
          retention-days: ${{ github.event_name == 'pull_request' && 3 || 30 }}
```

- [ ] **Step 2: Add `retention-days` to the "Upload reports on failure" step**

In the same file, replace:

```yaml
      - name: Upload reports on failure
        if: failure()
        uses: actions/upload-artifact@v4
        with:
          name: reports
          path: app/build/reports
```

with:

```yaml
      - name: Upload reports on failure
        if: failure()
        uses: actions/upload-artifact@v4
        with:
          name: reports
          path: app/build/reports
          retention-days: ${{ github.event_name == 'pull_request' && 3 || 30 }}
```

- [ ] **Step 3: Validate YAML syntax**

Run: `python3 -c "import yaml; yaml.safe_load(open('.github/workflows/ci.yml'))" && echo VALID`
Expected: `VALID` printed, no parse error.

- [ ] **Step 4: Confirm both steps carry the expression and nothing else changed**

Run: `git diff .github/workflows/ci.yml`
Expected: exactly two added lines, each `          retention-days: ${{ github.event_name == 'pull_request' && 3 || 30 }}`, one under each `upload-artifact` step's `with:` block. No other lines touched.

- [ ] **Step 5: Commit**

```bash
git add .github/workflows/ci.yml
git commit -m "ci: shorten artifact retention on PR runs to preserve Actions storage quota"
```

---

## Out of scope (per spec)

- Enabling GitHub branch protection / required status checks (unavailable on this plan tier).
- Grouping rules, scheduling, or Dependency Dashboard customization beyond `config:recommended`.
- Merging the onboarding PR (#17) — separate, explicit user decision after this lands and CI is green.
