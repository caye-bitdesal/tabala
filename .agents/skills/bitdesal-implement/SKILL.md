---
name: bitdesal-implement
description: >-
  Implements a GitHub issue that references a specs/ feature spec: reads spec.json,
  branches from main or main-vX.Y.Z, commits once per issue task, then pushes
  and opens a PR to that same branch. Invoked via /bitdesal-implement. Use when the user
  runs that command or asks to implement a spec-backed GitHub issue end-to-end.
disable-model-invocation: true
---

# /bitdesal-implement

Turn a **spec-backed GitHub issue** into a merge-ready PR: load the issue,
read the linked spec under `specs/`, branch from the current `main` or `main-vX.Y.Z`,
implement **each issue task** in order with **one commit per task**, then push
and open a PR against that same base branch.

Invoke with: `/bitdesal-implement` (optional `#42` or issue URL on the same line).

**Source of truth for behavior:** `specs/<feature-slug>/spec.json` (not the HTML).  
**Repo rules:** `AGENTS.md` and referenced docs in the spec (`overview`,
`data_model_refs`, prerequisites).

This skill **commits, pushes, and opens a PR** — that is intentional when the
user invokes it (overrides generic “do not push” guidance in `AGENTS.md` for
this run only).

## Invocation

```text
/bitdesal-implement #42
/bitdesal-implement https://github.com/<owner>/<repo>/issues/42
/bitdesal-implement
```

With no issue id/URL, ask which GitHub issue to implement (number or link).

## Android Studio

**Discovery:** project copy at `.agents/skills/bitdesal-implement/` (this file).  
**Personal slash command (any IDE):** `~/.cursor/skills/bitdesal-implement/` —
symlink or copy from this folder (same pattern as `bitdesal-create-release`).

In **Android Studio** agent chat, follow IDE tool guardrails:

| Action | Use |
|--------|-----|
| Read / edit sources | Built-in file tools (`read_file`, `replace_file_content`, `write_file`, `multi_replace_file_content`) — not shell `cat`/`sed` |
| Search | `grep`, `find_files`, `find_declaration`, `find_usages` |
| `git`, `gh`, `./gradlew` | `run_shell_command` — **one at a time**; pass project root as `directory` (cwd does not persist) |
| Missing issue # | `ask_user` |

Gradle builds and tests are sequential shell commands. Do not parallelize shell
with builds or device tools.

## Preconditions (blocking)

Before loading the issue, verify:

| Check | Action if it fails |
|-------|-------------------|
| Current branch is `main` or `main-vX.Y.Z` | Stop on detached HEAD or any other name. Ask the user to check out an allowed branch, sync it with its namesake on `origin`, then re-run. |
| Working tree | Prefer clean tree. If there are uncommitted changes, stop and ask the user to commit, stash, or discard — do not mix unrelated work into spec commits. |
| `gh` CLI | Issue view and PR create require `gh` authenticated for this repo. |
| Issue references a spec | Body must point at `specs/<feature-slug>/` (see [reference.md](reference.md)). If missing, ask for the spec path or slug. |

Capture **`BASE_BRANCH`** from `git branch --show-current` before switching branches.
Require an exact match against the extended regex `^main(-v[0-9]+\.[0-9]+\.[0-9]+)?$`.
Each version component is a non-negative decimal integer (e.g. `main-v1.0.0`, `main-v1.0.1`).
Keep the captured name for sync and PR creation. In separate shell calls, substitute its
literal value for `$BASE_BRANCH`; never infer it from the feature branch or default to `main`.

## Workflow checklist

```text
Implement Progress:
- [ ] Step 0: Preconditions (allowed base branch, clean tree, gh)
- [ ] Step 1: Load GitHub issue and normalize tasks
- [ ] Step 2: Load spec.json (+ images/docs as needed)
- [ ] Step 3: Map issue tasks ↔ spec tasks; confirm order
- [ ] Step 4: Create branch spec/<feature-slug>
- [ ] Step 5: For each task — implement, test, commit
- [ ] Step 6: Final verification tests
- [ ] Step 7: Push branch and open PR
- [ ] Step 8: Deliver summary to user
```

### Step 1: Load GitHub issue and normalize tasks

Use `gh issue view` (see [reference.md](reference.md)). Build a table:

| Field | Notes |
|-------|--------|
| `issue_number` | GitHub issue # |
| `title` | Issue title |
| `spec_slug` | Parsed `feature_slug` directory under `specs/` |
| `spec_path` | `specs/<feature-slug>/spec.json` |
| `tasks[]` | Ordered list from issue checkboxes or numbered tasks |

Each task: `id` (e.g. `T1`), `title`; only **unchecked** items are in scope unless the user says otherwise.

If all tasks are checked, confirm before continuing. Map by title when ids are missing but titles match `spec.json`.

### Step 2: Load the spec

1. Read **`specs/<feature-slug>/spec.json`** end-to-end.
2. Read **`AGENTS.md`** (always).
3. Use **`spec.html`** for layout reference only; JSON wins on conflicts.
4. Verify prerequisite slugs in `overview` / `data_model_refs`; stop if code is missing.
5. Read **`images/`** for UI tasks.

Spec vs issue conflict → favor spec; if the issue contradicts it, ask the user.

### Step 3: Map tasks and plan order

- Implement **only** tasks listed in the issue.
- Order by **`dependencies`** in `spec.json`; issue checkbox order is tiebreaker.
- Note per task: `module`, `target`, `components`, `acceptance_criteria`, Gradle tests.

Show a short plan before large edits when there are 3+ tasks.

### Step 4: Create the implementation branch

Verify the current branch still matches the captured **`BASE_BRANCH`**.
When safe, run `git pull --ff-only origin "$BASE_BRANCH"` before branching. Stop if sync fails.

```bash
git checkout -b spec/<feature-slug>
```

Example: `spec/spec-02-contracts`. If branch exists, ask the user before reusing.

### Step 5: Implement — one commit per task

For **each** issue task in order:

1. Implement **only** that task.
2. Run **targeted** tests ([reference.md](reference.md), spec acceptance).
3. `git add` only this task’s files (never secrets).
4. **One commit** per [reference.md](reference.md).
5. Hook failure → fix and **new** commit (no amend unless user git rules allow).

Do not combine tasks in one commit unless inseparable — say so in the body.

### Step 6: Final verification

```bash
./gradlew :server:test :app:shared:jvmTest
```

Add wasm/other modules from spec acceptance when in scope. Fix on new commit(s).

### Step 7: Push and open PR

```bash
git push -u origin HEAD
gh pr create --base "$BASE_BRANCH" --title "..." --body "..."
```

Template in [reference.md](reference.md). Use `Closes #N` when the full issue is done.

### Step 8: Summary for the user

See template in [reference.md](reference.md) (summary section) or prior skill versions in git history.

## Role and tone

Senior KMP engineer: spec-first, minimal diff, English code/API, i18n for UI strings,
no banned stacks from `AGENTS.md`.

## Notes

- [reference.md](reference.md) — issues, commits, `gh`, PR, tests.
- Partial issues (T2–T4 only) are normal.
- **bitdesal-review-last-commit** may run after each commit if the hook is installed.