# Agent guides for Tabala

Supplemental instructions for AI agents, imported into the root `AGENTS.md` with `@` lines so that
**Gemini in Android Studio** (and any tool that reads repo-local Markdown) applies them to every prompt.

They are adapted from the Weel Android guides (`picalandroid/docs/agent/`) to Kotlin Multiplatform:
shared code lives in `commonMain`, DI is Koin, networking is Ktor Client in `:core`, and persistence
is SQLite on `:server` (no Room).

| File | Covers |
|------|--------|
| [kmp-android.md](kmp-android.md) | Android target: `:app:androidApp`, source sets, expect/actual, Koin on Android |
| [android-lifecycle.md](android-lifecycle.md) | Activity, Compose effects, lifecycle-aware collection, process death |
| [compose.md](compose.md) | Compose Multiplatform UI in `:app:shared` |
| [state-and-flows.md](state-and-flows.md) | `*UiState`, `StateFlow`, one-shot events |
| [coroutines.md](coroutines.md) | Scopes, dispatchers per target, cancellation |
| [repositories-http.md](repositories-http.md) | Repositories over `MuixerangaApi` (Ktor Client) |
| [paging.md](paging.md) | Paged lists against the REST API |
| [kotlin-style.md](kotlin-style.md) | Kotlin style rules |
| [naming.md](naming.md) | Naming rules |
| [testing.md](testing.md) | Tests per module and source set |
| [pull-requests.md](pull-requests.md) | PR base branch and description |

Cursor rules in `.cursor/rules/` stay as short per-folder summaries; when they disagree with these
guides, **these guides and `AGENTS.md` win**.
