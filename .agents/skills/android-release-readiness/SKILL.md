---
name: android-release-readiness
description: Weel-specific release readiness gates. Use instead of the global android-release-readiness skill when auditing this repo (/android-release-readiness).
---

# Release readiness (Weel)

Read **[`docs/release/readiness.md`](../../docs/release/readiness.md)** first. **Never** require local `./gradlew :app:bundleRelease`.

## Step 0 — CI evidence (required)

Run [`scripts/release-readiness-from-ci.sh`](../../scripts/release-readiness-from-ci.sh):

| Scenario | Command |
|----------|---------|
| Pre-RC / integration branch | `./scripts/release-readiness-from-ci.sh --branch <integration-branch>` |
| RC verification | `./scripts/release-readiness-from-ci.sh --tag <rc-tag>` (e.g. `rc-1_0_8-1`) |
| Known run | `./scripts/release-readiness-from-ci.sh --run-id <databaseId>` |

Requires `gh auth login`, `jq`, and `android` CLI. Read output **`.scratch/release-readiness/ci-gate-summary.json`**.

If the user names an RC tag, prefer `--tag` so **Size / R8** uses the CI `release-aab` artifact (not `app/release/*.aab` on disk).

## Gates

1. **Build** — from `ci-gate-summary.json`:
   - **Pre-RC:** `pr_releasebuild.status` → 🟢 green / 🟡 yellow / 🔴 red.
   - **RC:** `release_bundle.status` → 🟢 only if `build_release_aab` succeeded; include run URL.
   - 🔴 if `gh` unavailable or no successful CI run when verifying ship.
2. **Size and R8** — from `size_r8` in the same JSON (requires RC download):
   - 🔴 if `r8_enabled` is false.
   - 🟡 if `baseline_note` reports shrinking regression vs [`docs/release/last-analyze.json`](../../docs/release/last-analyze.json).
   - 🟡 skipped if only `--branch` was used (no AAB artifact on PR CI).
   - Optionally run `./gradlew :app:analyzeReleaseR8Config` locally as extra signal (may fail without signing/R8 graph).
3. **Play policy** — `play-policy-insights` skill; copy overall status.
4. **Security** — `android-permissions-security` and `android-intent-security`. 🔴 for Critical.
5. **Stability** — [`docs/release/thresholds.md`](../../docs/release/thresholds.md) (Sentry release health; Crashlytics/`android signals` not required). 🟡 inconclusive volume or yellow rules. 🔴 red rules in thresholds.
6. **Critical journeys** — `journeys/` via `android-journeys`. 🔴 any fail; 🟡 missing folder.

## Output

Write **`release-report.md`**: worst gate wins; cite `ci-gate-summary.json` URLs and version from `size_r8`. Remediation checklist. Do not publish or tag.