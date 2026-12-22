# Tabala — esquema de módulos

**Tabala** es el monorepo Kotlin Multiplatform de la Muixeranga d'Elx: modelos compartidos y cliente HTTP (`:core`), API en el VPS (`:server`) y clientes Compose Multiplatform (objetivo v1: webapp `wasmJs` en `:app:webApp`; Android y escritorio fuera de alcance v1).

Lo que **no** vive en este repo (pero se conecta al backend):

- Web pública (Astro) → `api.<dominio>` (rutas públicas `/api/v1/public/*`).

---

## Vista general

```mermaid
flowchart TB
    subgraph clients["Clientes (Compose Multiplatform)"]
        webApp[":app:webApp (v1 wasmJs)"]
        androidApp[":app:androidApp (futuro)"]
        desktopApp[":app:desktopApp (futuro)"]
        shared[":app:shared"]
        webApp --> shared
        androidApp --> shared
        desktopApp --> shared
    end

    core[":core (DTOs v0.2 + MuixerangaApi)"]
    shared --> core

    server[":server"]
    server --> core

    shared -->|"MuixerangaApi (Ktor Client + JSON)"| server
    extWeb["Web pública Astro (fuera del repo)"]
    extWeb -->|"API pública"| server

    server --> db[("SQLite v0.2 (WAL + FK)")]
    server --> files["files/ — fotos y documentos"]
```

---

## Módulos Gradle

| Módulo | Tipo | Qué contiene | Despliegue |
|--------|------|--------------|------------|
| `:core` | KMP library | DTOs `@Serializable` v0.2, enums, etiquetas i18n, validación y `MuixerangaApi` (Ktor Client) | No se despliega solo; va dentro de server y apps |
| `:server` | JVM application | Ktor 3.x, SQLite v0.2, SQLDelight + Flyway (`V1` + `V2`), Google OIDC + sesiones JWT, ficheros (`stored_files`) | Fat JAR al VPS (`api.<dominio>`) |
| `:app:shared` | KMP + Compose | UI Material 3, ViewModels, repositorios, Koin (`commonMain` + targets) | Empaquetado en cada cliente |
| `:app:webApp` | Wasm (`wasmJs`) app | Entrada navegador de la webapp de gestión (v1) | Static hosting (`admin.<dominio>`) |
| `:app:androidApp` | Android app | `Application`, manifest, arranque Koin (fuera de v1) | APK/AAB |
| `:app:desktopApp` | JVM app | `main()` escritorio (fuera de v1) | Binario desktop |

---

## `:core`

- **Rol:** contrato de datos y cliente HTTP compartido entre backend y clientes.
- **Incluye:** DTOs v0.2 alineados con `docs/especificacion-tecnica.md` v1.3 y `docs/decisiones.md` (IDs UUID, fechas ISO 8601 UTC, `MoneyCents`, `PatchField<T>`, `GeoPoint`, enums en inglés, etiquetas i18n) y **`MuixerangaApi`** (Ktor Client).
- **Excluye:** UI Compose, Koin, servidor Ktor, SQL.
- **Source sets:** `commonMain` (+ targets JVM/Android/Wasm/JS para compilar en KMP).

---

## `:server`

- **Rol:** fuente de verdad de la colla (miembros, organigrama, eventos, contratos, inventario, figuras, documentos, asistencia…).
- **Stack:** Ktor 3.x (JVM 21), SQLite en modo WAL (`foreign_keys = ON`, `busy_timeout = 5000`, escritor dedicado + pool de lectores), SQLDelight (consultas), Flyway (aplica migraciones al arrancar).
- **Esquema v0.2:** `server/src/main/sqldelight/migrations/V1__initial_schema.sqm` (DDL) y `V2__seed.sqm` (semillas) → `./gradlew :server:generateMainTabalaDatabaseMigrations` genera `db/migration/*.sql` en el JAR.
- **Auth:** **Google Sign-In (OpenID Connect, solo por invitación) + sesiones propias** (JWT HS256 de 15 min + refresh token opaco rotatorio de 30 días en `google_identities`, `sessions` y `refresh_tokens`); **sin contraseñas**.
- **Ficheros:** metadatos en `stored_files` y binarios con nombres aleatorios bajo `FILES_DIR`.
- **Variables típicas en VPS:** `DB_PATH`, `FILES_DIR`, `PUBLIC_BASE_URL`, `CORS_ORIGINS`, `GOOGLE_CLIENT_IDS`, `JWT_SECRET`, `BOOTSTRAP_ADMIN_EMAIL`.

---

## `:app:shared`

- **Rol:** toda la lógica y UI compartida de la aplicación de gestión.
- **Incluye:** Compose Multiplatform Material 3, MVVM (`StateFlow`), repositorios sobre `MuixerangaApi`, módulos Koin.
- **Plataforma:** lógica en `commonMain`; `*Main` (`wasmJsMain`, `androidMain`, `jvmMain`) solo para bindings `expect`/`actual` (puente DOM de Google Identity Services, descarga de ficheros en navegador, sincronización de URL, etc.).
- **Depende de:** `:core` (DTOs + `MuixerangaApi`), **no** de `:server` en Gradle (solo HTTP en runtime).

---

## Entradas de cliente (delgadas)

| Módulo | Responsabilidad |
|--------|-----------------|
| `:app:webApp` | Bundle Wasm (`wasmJs`) + `index.html` con Google Identity Services (objetivo v1) |
| `:app:androidApp` | Iniciar Koin, tema, actividad única que monta UI compartida (fuera de v1) |
| `:app:desktopApp` | Ventana Compose + Koin (fuera de v1) |

Las pantallas nuevas van en `:app:shared`, no duplicadas por plataforma salvo necesidad real.

---

## Dependencias entre módulos

```text
:app:webApp      ──► :app:shared ──► :core
:app:androidApp  ──► :app:shared ──► :core
:app:desktopApp  ──► :app:shared ──► :core

:server          ──► :core
```

---

## Flujo de datos en runtime

1. El usuario inicia sesión con **Google Sign-In (OpenID Connect)** en el cliente e intercambia el ID token en `POST /api/v1/auth/google`.
2. **`:server`** verifica el ID token contra JWKS de Google, comprueba la invitación/cuenta, crea sesión (`sessions` + `refresh_tokens`) y emite un **JWT HS256** (15 min) más cookie `mux_refresh` (web) o refresh token (nativo).
3. El cliente llama a `https://api.<dominio>/api/v1/…` mediante **`MuixerangaApi`** (`:core`) con `Authorization: Bearer <jwt>`.
4. **`:server`** valida JWT, sesión, rol y consentimiento RGPD, y lee/escribe en SQLite v0.2.
5. Las respuestas JSON se deserializan a DTOs de **`:core`** y los **ViewModels** en `:app:shared` reducen estado → **Compose** pinta la UI.

---

## Carpetas de apoyo (no módulos)

| Ruta | Uso |
|------|-----|
| `specs/` | Especificaciones de producto (`spec.json` / `spec.html`) antes de implementar |
| `docs/` | Documentación técnica (`especificacion-tecnica.md`, `decisiones.md`, `agent/`, este fichero) |
| `AGENTS.md` | Guía fuente de verdad para agentes y contribuidores (stack, convenciones) |

---

## Esquema de base de datos (v0.2)

Migraciones Flyway generadas desde SQLDelight (`server/src/main/sqldelight/migrations/`):

- **`V1__initial_schema.sqm`** — 24 tablas del modelo v0.2 con bloqueo optimista (`version`) en raíces de agregado y referencias de ficheros a `stored_files`:
  - **Medios:** `stored_files`
  - **Identidad y autenticación:** `users`, `user_accounts`, `google_identities`, `sessions`, `refresh_tokens`, `user_guardians`
  - **Organigrama:** `areas`, `org_roles`, `org_role_holders`
  - **Operaciones:** `events`, `event_gallery`, `event_figures`, `event_groups`, `attendance`, `contracts`, `inventory_items`, `inventory_variants`, `documents`
  - **Colla y repertorio:** `groups`, `achievements`, `figures`, `position_types`, `positions` (legacy; ver v0.3)
- **`V2__seed.sqm`** — datos iniciales (§12.1–§12.2): 1 colla propia («Muixeranga d'Elx»), 8 áreas (`junta` + 7 áreas de trabajo), 40 cargos (`org_roles`) y 10 tipos de posición (`position_types`). No inserta personas ni titulares.
- **`V3__figure_templates_lineups.sqm`** (SPEC-06 v1.4) — añade `figure_templates`, `template_slots`, `lineups`, `lineup_positions`; `figures.default_template_id`; migra filas de `positions` → plantillas; elimina `positions`.

---

## Referencias

- [AGENTS.md](../AGENTS.md) — stack y convenciones de código
- [docs/especificacion-tecnica.md](./especificacion-tecnica.md) — especificación de producto y técnica (v1.4, modelo v0.3 en figuras)
- [docs/decisiones.md](./decisiones.md) — decisiones de implementación
