# Tabala

Kotlin Multiplatform monorepo for **Muixeranga d'Elx** colla operations: shared domain models and HTTP client (`:core`), a Ktor API on the VPS (`:server`), and Compose Multiplatform clients (`:app:shared` + `:app:webApp` for v1 management webapp; Android and desktop targets outside v1 scope). The public Astro site lives outside this repository and talks to `api.<domain>` public routes.

**Current state (in active platform build-out):** the Gradle layout, server infrastructure, and SQLite v0.2 schema are in place; auth, shared contract DTOs, and product slices are landing incrementally from `specs/`.

| Area | Status |
|------|--------|
| **`:core`** | Shared KMP library wired into server and apps for v0.2 `@Serializable` DTOs, enums, i18n labels, shared validation, and `MuixerangaApi` (Ktor Client). Currently contains `ApiErrorResponse`; full v0.2 contracts land in `platform-core-contract`. |
| **`:server`** | Ktor 3.x on Netty (`GET /api/health`, Koin, CORS, StatusPages, request logging), SQLite with WAL + foreign keys + single-writer/reader pool, and Flyway applying **schema v0.2** (`V1__initial_schema.sqm` with 24 tables + `V2__seed.sqm` with 8 areas, 40 `org_roles`, own group, and 10 `position_types`). Google OIDC auth, file storage, and feature REST routes follow next. |
| **`:app:shared`** | Compose Material 3 shared UI module; navigation, ViewModels, and repositories over `MuixerangaApi` land in upcoming web slices. |
| **Clients** | `:app:webApp` (`wasmJs`, v1 management webapp), plus `:app:androidApp` and `:app:desktopApp` (out of v1 scope) bootstrap and embed shared UI. |

For module boundaries and deployment intent, see [docs/module-schema.md](./docs/module-schema.md). Product spec and decisions: [docs/especificacion-tecnica.md](./docs/especificacion-tecnica.md) and [docs/decisiones.md](./docs/decisiones.md). Agent and contribution conventions: [AGENTS.md](./AGENTS.md).

### Stack

Kotlin **2.4**, Compose Multiplatform, **Koin** (DI), **Ktor** (server + `MuixerangaApi` client in `:core`) + kotlinx.serialization, **SQLite** (SQLDelight schema/queries, Flyway migrations `V1` + `V2`), **Google Sign-In (OpenID Connect)** + backend **HS256 JWT & rotating refresh sessions** (no passwords).

### Running the apps

Use the run configurations in your IDE, or:

- Android: `./gradlew :app:androidApp:assembleDebug`
- Desktop: `./gradlew :app:desktopApp:run` (hot reload: `:app:desktopApp:hotRun --auto`)
- Server: copy [server/.env.local.example](server/.env.local.example) to `server/.env.local`, then  
  `set -a && source server/.env.local && set +a && ./gradlew :server:run` — listens on `8080`; default DB `data/muixeranga.db` (override with `DB_PATH`).  
  `CORS_ORIGINS` must list the webapp origin (wasm dev server: `http://localhost:8081` — see [app/webApp/webpack.config.d/devServer.js](app/webApp/webpack.config.d/devServer.js)).
- Web:
  - Wasm (v1 target): `./gradlew :app:webApp:wasmJsBrowserDevelopmentRun` — open **`http://localhost:8081`** (not `127.0.0.1`). The dev server proxies `/api` to Ktor on `8080` and injects `API_BASE_URL=http://localhost:8081/api/v1` so session cookies work. A **401** on `POST /api/v1/auth/refresh` before login is normal (no session yet).
  - JS: `./gradlew :app:webApp:jsBrowserDevelopmentRun`

`kotlin-js-store/` is gitignored; Yarn lockfiles are generated locally by the Kotlin/JS Gradle plugin when you build web targets.

### Running tests

- Server: `./gradlew :server:test`
- Core (JVM): `./gradlew :core:jvmTest`
- Shared (desktop/JVM): `./gradlew :app:shared:jvmTest`
- Android host tests: `./gradlew :app:shared:testAndroidHostTest`
- Web: `./gradlew :app:shared:wasmJsTest`

### Learn more

- [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)
- [Compose Multiplatform](https://kotlinlang.org/compose-multiplatform/)
