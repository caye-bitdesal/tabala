# bitdesal-implement

End-to-end workflow: **GitHub issue → spec → branch → commits → PR**.

## What it does

1. Loads a GitHub issue that references `specs/<feature-slug>/`.
2. Reads **`spec.json`** (and `AGENTS.md`) for full implementation detail.
3. Verifies you are on **`main`** with a clean working tree.
4. Creates branch **`spec/<feature-slug>`** (e.g. `spec/spec-02-contracts`).
5. Implements each **unchecked task** in the issue — **one git commit per task**.
6. Runs Gradle tests, **pushes** the branch, and opens a **PR to `main`**.

## Installation (Android Studio + Cursor)

| Location | Purpose |
|----------|---------|
| **`.agents/skills/bitdesal-implement/`** (this repo) | **Android Studio** project skill discovery |
| **`.cursor/skills/bitdesal-implement/`** | Symlink to `.agents/…` for Cursor in this repo |
| **`~/.cursor/skills/bitdesal-implement/`** | Personal copy — `/bitdesal-implement` from any project (like `bitdesal-create-release`) |

After clone, link Cursor and home install:

```bash
# From Tabala repo root
ln -snf ../../.agents/skills/bitdesal-implement .cursor/skills/bitdesal-implement
ln -snf /home/caye/bitdesal/professional_projects/tabala/.agents/skills/bitdesal-implement ~/.cursor/skills/bitdesal-implement
```

Edit **`SKILL.md` here**; keep symlinks pointed at this folder.

## Prerequisites

- `gh` authenticated for the repo
- Issue body links the spec (see [reference.md](reference.md))
- On **`main`**, synced with `origin/main`

## How to invoke

**Android Studio** or **Cursor** agent chat:

```text
/bitdesal-implement #42
```

```text
/bitdesal-implement https://github.com/<owner>/<repo>/issues/42
```

## Issue template (recommended)

```markdown
## Spec

- `specs/spec-02-contracts/spec.json`

## Tasks

- [ ] **T1** — …
- [ ] **T2** — …
```

Task ids and titles should match `tasks[]` in `spec.json` from **bitdesal-create-kmp-spec**.

## Related

- **bitdesal-create-kmp-spec** — generate the spec and tasks
- **bitdesal-evaluate** — fix AI review comments on the resulting PR