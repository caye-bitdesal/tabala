# BitDesal Implement — Reference

## Recommended GitHub issue shape

Issues should link the spec and list tasks as checkboxes aligned with
`spec.json` `tasks[].id` / `title`.

```markdown
## Spec

- JSON: `specs/spec-02-contracts/spec.json`
- Human: `specs/spec-02-contracts/spec.html`

## Tasks

Implement in order (one PR, agent commits once per task):

- [ ] **T1** — Contracts.sq + ContractService
- [ ] **T2** — ContractRoutes + OpenAPI + permission tests
- [ ] **T3** — MuixerangaApi contracts + ContractsRepository + ContractsViewModel
- [ ] **T4** — ContractsScreen (Kanban + Table) + drawers/modals
```

Optional: `## Scope` noting subset (e.g. server-only), or `Depends on #38`.

### Parsing spec path from the issue

Accept any of:

| Pattern | Example |
|---------|---------|
| Backtick path | `` `specs/spec-02-contracts/spec.json` `` |
| Relative path | `specs/platform-files/spec.json` |
| Directory only | `specs/spec-03-calendar/` |
| Slug mention | `feature_slug: spec-03-calendar` or “spec-03-calendar spec” |

Derive **`feature_slug`** = parent directory name under `specs/` (e.g.
`spec-02-contracts`). Verify `specs/<feature-slug>/spec.json` exists.

## Loading the issue with `gh`

From repo root:

```bash
gh issue view <number> --json title,body,state,labels,url
gh issue view <number>   # human-readable body for checkbox parsing
```

Checkbox lines: `- [ ] **T1**` or `- [ ] T1 — Title`. Strip completed `[x]` items
from the implementation list unless the user wants a full re-do.

## Branch naming

| `feature_slug` (from spec.json) | Git branch |
|---------------------------------|------------|
| `spec-02-contracts` | `spec/spec-02-contracts` |
| `platform-server-auth` | `spec/platform-server-auth` |

Rule: `spec/` + slug exactly as in `spec.json` `feature_slug` or directory name.

## Commits (one per issue task)

Use AGENTS.md prefixes: **`feat:`** for new feature work (default for spec tasks),
**`fix:`** for defect fixes during implementation, **`test:`** for test-only commits
(rare — prefer same commit as the behavior).

### Subject

```text
feat: [<feature-slug> <task-id>] Short title from spec task
```

Examples:

```text
feat: [spec-02-contracts T1] Contracts.sq + ContractService
feat: [platform-files T2] FileStorageService + routes
```

Keep subject ≤ ~72 characters; abbreviate the spec title if needed.

### Body (HEREDOC for `git commit`)

```text
Implements issue #<N> task <task-id>: <task title>

Spec: specs/<feature-slug>/spec.json
Components: <comma-separated from spec task>

<One or two sentences: what was implemented and any notable edge cases.>
```

### Git steps (per task)

1. `git status` / `git diff` — stage only this task’s files.
2. `git commit` with HEREDoc message.
3. Record short SHA for the summary.
4. Never `git config` changes; no `--no-verify` unless the user asks.

## Tests after each task

| Task `target` / module | Typical command |
|------------------------|-----------------|
| `server` / `:server` | `./gradlew :server:test` (+ focused class if large) |
| `shared` / `:app:shared` | `./gradlew :app:shared:jvmTest` |
| `core` / `:core` | `./gradlew :core:jvmTest` or module’s JVM tests |
| Web in `client_scope.web` | `./gradlew :app:webApp:compileKotlinWasmJs` |
| Android-specific (rare) | `./gradlew :app:androidApp:testDebugUnitTest` |

Prefer acceptance lines in the spec task and spec `overview` acceptance block.

## Pull request

### Title

```text
feat(<area>): <feature_name from spec.json or short slug title>
```

Example: `feat(contracts): SPEC-02 Contractacions (issues #42)`.

### Body template

```markdown
## Summary
- Implements GitHub issue #N for `specs/<feature-slug>/`.
- Tasks: T1, T2, … (list completed).

## Spec
- [spec.json](specs/<feature-slug>/spec.json)

## Test plan
- [ ] `./gradlew :server:test :app:shared:jvmTest` (and wasm compile if web)
- [ ] Manual: … (from spec acceptance / UI tasks)

Closes #N
```

### Create

```bash
git push -u origin HEAD
gh pr create --base "$BASE_BRANCH" --title "$(cat <<'EOF'
feat(contracts): SPEC-02 Contractacions

EOF
)" --body "$(cat <<'EOF'
## Summary
...

Closes #42
EOF
)"
```

Use `Fixes #N` instead of `Closes #N` if only part of the issue is done and the
user asked not to auto-close.

## When to stop and ask

- Detached HEAD, branch other than `main` or `main-vX.Y.Z` (see the exact rule in [SKILL.md](SKILL.md)), or dirty tree before branching.
- No spec path in issue and user did not supply one.
- Spec prerequisite feature clearly not in codebase.
- Issue task not found in `spec.json` `tasks`.
- Product/RGPD ambiguity in spec vs `docs/especificacion-tecnica.md`.
- Branch `spec/<slug>` already exists with unrelated history.

## Step 8 summary template

```markdown
## BitDesal implement — summary

**Issue:** #N — [title]
**Spec:** `specs/<feature-slug>/`
**Branch:** `spec/<feature-slug>` → `<BASE_BRANCH>`
**PR:** [url]

### Commits (one per task)
- **T1** — [title]: [`sha`] …

### Tests
- [commands] — pass/fail

### Notes
- …
```

## Related skills

- **bitdesal-create-kmp-spec** — authored the `spec.json` / tasks.
- **bitdesal-evaluate** — triage AI PR review after this PR (one commit per finding).
- **bitdesal-review-last-commit** — optional hook after each implement commit.