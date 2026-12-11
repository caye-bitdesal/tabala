# AGENTS.md

Guidance for AI coding agents working on **Tabala** (Muixeranga d'Elx). This file is the source of truth for agent behavior in this repo. If other docs or prompts (e.g. `.github/scripts/ai_review.py`, BitDesal skill templates) disagree, follow **AGENTS.md**.

**Android Studio:** Gemini reads this file on every prompt, and the detailed guides in
[`docs/agent/`](docs/agent/) are imported at the end with `@` lines, so they apply too. Edit
`docs/agent/` (not `.cursor/rules/`) to change team-wide agent rules. The Android guides are adapted
from the Weel Android app (`picalandroid`) to Kotlin Multiplatform.

## Project overview

Tabala is a **Kotlin Multiplatform** monorepo: shared domain models, a **Ktor** backend on the VPS, and **Compose Multiplatform** clients (Android, Desktop JVM, Web JS/Wasm). Product scope covers colla operations — members, events, areas, contracts, inventory, figures, documents, attendance — aligned with the backend data model and API contract.

Public web (Astro) and the management webapp are separate deployables; they talk to `api.<domain>` (Google Sign-In ID tokens exchanged for backend HS256 JWT + refresh sessions — **no Firebase**).

## Language

**Code and contracts are English.** Write code, comments, tests, commit messages (when you author them), feature specs under `specs/` that drive implementation, SQLite table/column names, Flyway/SQLDelight migration identifiers, REST path segments, query parameters, JSON property names, server log messages, and API error `code` / machine-oriented fields in **English**. Identifiers and string literals in source stay English; do not embed Valencian or Spanish UI copy in Kotlin/JS except inside i18n resources.

**Apps are trilingual for users.** Management clients (and user-facing surfaces that share the same i18n stack) support **Valencian (`ca`)**, **Spanish (`es`)**, and **English (`en`)** according to the signed-in user’s locale (e.g. `preferred_locale` on the profile). All labels, messages, and formatting shown in the UI must go through i18n (`enumLabels`, Compose/string resources, web copy) so every supported locale is kept in parity. The server API stays locale-neutral (English JSON); localization is a client concern unless a spec explicitly adds locale-aware content endpoints.

**Other exceptions:**

- **Product / legal docs** in `docs/` may stay in the team’s working language; when implementing from them, map concepts to English names in code and API.
- **Proper nouns** (e.g. colla name, place names) stay as given when stored or displayed for users.

## Tech stack

| Area | Choice |
|------|--------|
| Language | Kotlin (idiomatic) |
| UI | Compose Multiplatform + Material 3 in `:app:shared` (v1 target: Web `wasmJs` via `:app:webApp`) |
| Architecture | MVVM + repositories; domain/DTOs, shared validation, i18n enum labels and `MuixerangaApi` (Ktor Client) in `:core` |
| DI | **Koin** (`koin-core`, `koin-compose`, `koin-ktor`, platform modules) |
| Client networking | Ktor Client + kotlinx.serialization (JSON) in `:core` |
| Server | Ktor 3.x (JVM 21), Flyway migrations, REST JSON API |
| Persistence | **SQLite** (WAL, `foreign_keys=ON`) — authoritative on **`:server`**: schema v0.2 in SQLDelight migrations (`server/src/main/sqldelight/migrations/V<n>__<name>.sqm`), exported to `db/migration/*.sql` and applied by **Flyway** at startup; queries via SQLDelight. Optional **SQLDelight cache** on Android/JVM clients in future phases |
| Auth | **Google Sign-In** (OpenID Connect, invite-only) + own backend sessions (HS256 JWT 15 min + rotating refresh token 30 d); **no Firebase, no passwords on server** |
| Reactivity | Coroutines, `StateFlow` / `SharedFlow`, ViewModels in `commonMain` where possible |
| Serialization | kotlinx.serialization; contract per `docs/especificacion-tecnica.md` v1.3 (model v0.2) and `docs/decisiones.md` |

### Banned / do not introduce

- **Firebase** — use Google Sign-In (OIDC) + own sessions only.
- **Exposed** — use SQLDelight + Flyway.
- **Hilt, Dagger, Metro** — use Koin only.
- **Retrofit** on new code — prefer Ktor Client in shared code (`:core`).
- **Room** — not multiplatform; use SQLDelight for SQLite on KMP/JVM/Android.
- **XML layouts** for screens — UI is Compose. XML for Android manifest/resources only.
- **Navigation 3** unless explicitly requested — use Navigation Compose 2 consistently in `commonMain`.
- Storing **passwords**, Google ID tokens, or raw refresh tokens in the repo or server DB.

## Repository layout

```
core/                 # @Serializable v0.2 DTOs, enums, i18n labels, shared validation, MuixerangaApi (Ktor Client), no UI
server/               # Ktor app, SQLite v0.2, Flyway, Google OIDC + JWT/session auth, file storage
app/shared/           # Compose UI, ViewModels, repositories, Koin modules (commonMain + targets)
app/androidApp/       # Android entry (out of v1 scope)
app/desktopApp/       # JVM desktop entry (out of v1 scope)
app/webApp/           # Web wasmJs browser entry (v1 management webapp)
docs/                 # especificacion-tecnica.md (product source of truth) + decisiones.md
specs/                # Feature specs (read before implementing a feature)
```

Gradle modules: `:core`, `:server`, `:app:shared`, `:app:androidApp`, `:app:desktopApp`, `:app:webApp`.

## Backend alignment

- **Source of truth** for colla data: server SQLite + uploaded files under `files/`.
- **Roles:** `member`, `technical`, `board`, `admin` — enforce on server; client reflects forbidden actions in UI.
- **Public vs private:** respect RGPD — no public profile without `consent.publicProfile`; minors never public; do not expose internal notes or amounts on public routes.
- **Relations:** persist one side of each relation; derive the other (see backend stack doc).
- **Deploy:** fat JAR to VPS only; do not assume Gradle runs on the 2 GB server.

## Dependency injection (Koin)

- Define modules in `:app:shared` (`commonMain`) and platform `*Main` for expect/actual bindings (e.g. GIS DOM bridge, browser file download, URL sync on `wasmJsMain`).
- Start Koin in each app module's `Application` / `main()` — not in composable bodies.
- ViewModels: `koinViewModel()` or constructor injection via Koin; pass interfaces, not platform singletons.
- Tests: `startKoin { modules(testModule) }` / `stopKoin()` or Koin test APIs; use fakes for repositories and `HttpClient`.

## UI conventions (Compose Multiplatform)

- **Unidirectional flow:** UI reads state, sends events to ViewModel.
- Collect flows with **`collectAsStateWithLifecycle()`** on every target (multiplatform `lifecycle-runtime-compose`); not `collectAsState()` in production UI.
- Correct side-effects: `LaunchedEffect`, `DisposableEffect` — no navigation as accidental composition side-effects.
- **File-level** `const val` and small private helpers **after imports**, before types (same habit as Weel/picalandroid).
- Previews where the target supports them; keep web/desktop-specific UI in the right source set.

## Android (KMP)

The Android app (`:app:androidApp`) follows modern Android practices, applied through shared code:

- **Single Activity**, edge-to-edge, 100% Compose; screens, ViewModels and navigation live in
  `app/shared/src/commonMain`, not in the Android module.
- Android-only APIs (Context, permissions, activity results, intents, file pickers) only in
  `app/shared/src/androidMain`, behind an `interface` bound in Koin or a small expect/actual.
- Koin starts in `TabalaApplication` with `androidContext(...)`; ViewModels never hold `Context`.
- Strings and images come from Compose Multiplatform resources (`composeResources/`), not `res/values`.
- Persistence on Android follows the KMP rules above: no Room; SQLDelight only if a spec adds an
  offline cache.

Details in [`docs/agent/kmp-android.md`](docs/agent/kmp-android.md) and
[`docs/agent/android-lifecycle.md`](docs/agent/android-lifecycle.md).

## ViewModels and state

- One `*UiState` per non-trivial screen; expose `StateFlow`; mutate with `MutableStateFlow.update { }` in `viewModelScope`.
- Do not add manual equality guards before `update` — `update` already skips equal values.
- Keep API mapping and role checks in repositories or domain layer, not scattered in composables.

## Data layer

- DTOs and enums live in `:core` (English property names per [Language](#language); `ca` / `es` / `en` labels in `enumLabels` for UI only).
- Repositories: interface in `commonMain`, implementation using Ktor + optional SQLDelight cache.
- Server: route → service → repository → SQLite; validate input; map errors to consistent HTTP status + JSON body.
- **Web (JS/Wasm):** no native SQLite — use in-memory cache or remote-only unless an explicit storage strategy is added.

## Specs-driven development

When implementing a feature, read **`specs/<feature>/`** (and backend specs if the flow is API-heavy) before coding. If spec and code conflict, ask the user.

## Testing

| Change type | Expected tests |
|-------------|----------------|
| ViewModel / repository / `:core` logic | `commonTest` or `jvmTest` in the owning module |
| Server routes / auth / SQL | `:server:test` |
| Android-specific wiring | `androidHostTest` / device tests when needed |
| Compose behavior | JVM/Android UI tests when interaction is non-trivial |

Run locally:

```bash
./gradlew :server:test :app:shared:jvmTest
```

Android unit tests when touching `androidMain`-only code: `./gradlew :app:androidApp:testDebugUnitTest` (when configured).

Do not add trivial wiring-only tests.

## Code quality priorities

1. **Bugs** — logic, nullability, concurrency, auth/role gaps, SQL/API mismatches.
2. **Platform correctness** — KMP source sets, Koin scopes, Ktor/Google OIDC/SQLDelight/Compose patterns.
3. **Understandability** — naming, single responsibility, constants over magic numbers.
4. **Reusability** — share logic in `:core` or `commonMain`; avoid duplicating DTO mapping.

**Simplicity:** one pass with a derived boolean beats two redundant filters unless order or draw semantics require otherwise.

## Agent workflow

- **Android Studio** — on-demand project skills in [`.agents/skills/`](.agents/skills/)
  (invoke `/bitdesal-implement`, `/bitdesal-evaluate`, etc.). Cursor may also use
  [`.cursor/skills/`](.cursor/skills/); edit `.agents/skills/` first when both exist.
- **Minimize scope** — smallest correct diff.
- **Match existing patterns** in the module you touch.
- **Ask** when product, RGPD, or schema choices are unclear.
- **Do not commit or push** unless the user asks.
- **Do not edit** CI/review scripts unless the task requires it.
- Commit prefixes when asked: `feat:`, `fix:`, `test:`, `spec:`, `care:`.
- Formatting: 4-space indent, 120-char lines (`.editorconfig`, shared with Android Studio's code style).

## Imported agent guides

@./docs/agent/kmp-android.md

@./docs/agent/android-lifecycle.md

@./docs/agent/compose.md

@./docs/agent/state-and-flows.md

@./docs/agent/coroutines.md

@./docs/agent/repositories-http.md

@./docs/agent/paging.md

@./docs/agent/kotlin-style.md

@./docs/agent/naming.md

@./docs/agent/testing.md

@./docs/agent/pull-requests.md

## References

- Product and technical spec: `docs/especificacion-tecnica.md` (v1.3)
- Implementation decisions: `docs/decisiones.md`
- Agent guides: [`docs/agent/`](docs/agent/) (imported above)
- BitDesal skills: [`.agents/skills/bitdesal-*`](.agents/skills/) (Studio) and
  `.cursor/skills/bitdesal-*` (Cursor; KMP-aware prompts)
