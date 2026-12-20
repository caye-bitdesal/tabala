# Project skills (Android Studio)

One folder per skill with a `SKILL.md` file. **Android Studio** discovers skills here
and in `~/.android-studio/skills/`. **Cursor** legacy path: `.cursor/skills/` (symlink
to here when noted below).

Invoke with **`/skill-name`** in agent chat (`disable-model-invocation` skills) or
when the description matches.

| Skill | Purpose |
|-------|---------|
| `bitdesal-implement/` | Spec-backed GitHub issue → branch `spec/<slug>` → one commit per task → PR |
| `bitdesal-create-kmp-spec/` | Interview KMP feature → `specs/<slug>/spec.json` + HTML |
| `bitdesal-evaluate/` | Triage AI PR review; one commit per valid finding |
| `bitdesal-kmp-use-case-spec/` | Reverse-engineer KMP codebase into use-case specs |
| `bitdesal-create-ci/` | GitHub Actions CI + AI review for KMP/server/Android |
| `bitdesal-review-last-commit/` | Local review of the last commit (+ optional git hook) |
| `bitdesal-draft-idea/` | Idea → PDF briefs |
| `bitdesal-create-kmp-spec/` | See `.cursor/skills/` copies for same names |

**Canonical for `bitdesal-implement`:** `.agents/skills/bitdesal-implement/`.  
Other BitDesal skills may still live only under `.cursor/skills/` until migrated.

**Personal skills (all projects):** `~/.cursor/skills/` (e.g. `bitdesal-create-release`,
`bitdesal-implement` symlink to this repo).