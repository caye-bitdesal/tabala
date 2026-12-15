# Project skills (Android Studio)

# Project skills (Android Studio)

One folder per skill with a `SKILL.md` file. Android Studio discovers skills here (or in `~/.android-studio/skills/`). Do **not** put skills in `.skills/` — that path is deprecated.

| Skill | Purpose |
|-------|---------|
| `android-performance-skill/` | ANRs, jank, memory, startup, profiling |
| `bitdesal-create-spec/` | Interview-driven feature spec + HTML artifact |
| `bitdesal-create-review/` | GitHub Actions AI PR review setup |
| `bitdesal-evaluate/` | Triage AI PR review issues |
| `bitdesal-cleanup/` | Dead-code and project cleanup |
| `bitdesal-implement/` | Spec-backed GitHub issue → branch `spec/<slug>` → one commit per task → PR |
| `bitdesal-create-kmp-spec/` | Interview KMP feature → `specs/<slug>/spec.json` + HTML |
| `bitdesal-evaluate/` | Triage AI PR review; one commit per valid finding |
| `bitdesal-kmp-use-case-spec/` | Reverse-engineer KMP codebase into use-case specs |
| `bitdesal-create-ci/` | GitHub Actions CI + AI review for KMP/server/Android |
| `bitdesal-review-last-commit/` | Local review of the last commit (+ optional git hook) |
| `bitdesal-draft-idea/` | Idea → PDF briefs |
| `bitdesal-create-kmp-spec/` | See `.cursor/skills/` copies for same names |

Invoke with `@skill-name` in agent chat or let the agent match the skill description.
