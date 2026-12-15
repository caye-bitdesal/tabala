# Android on Kotlin Multiplatform

Applies to `app/androidApp/**` and `app/shared/src/androidMain/**`.

Modern Android practices, adapted so that almost everything lives in shared code.

## Where code goes

| Code | Source set |
|------|------------|
| Screens, ViewModels, repositories, navigation, theme | `app/shared/src/commonMain` |
| DTOs, enums, validation, `MuixerangaApi` | `core/src/commonMain` |
| Android-only glue (Context, permissions, intents, file pickers, share sheet) | `app/shared/src/androidMain` |
| Application, Activity, manifest, launcher resources | `app/androidApp` |

- Write the feature in `commonMain` first. Add an `androidMain` file only when you need an Android API.
- **expect/actual** only for small platform seams (e.g. `expect fun rememberFilePicker(...)`,
  `expect class PlatformSettings`). Prefer an `interface` in `commonMain` + Koin binding per platform
  when the seam has more than one function.
- Never import `android.*` or `androidx.*` Android-only artifacts from `commonMain`.
  The JetBrains multiplatform artifacts (`org.jetbrains.androidx.lifecycle`, Navigation Compose,
  Compose Multiplatform) are fine in common code.

## App entry

- **Single Activity** (`MainActivity` in `:app:androidApp`) calling `enableEdgeToEdge()` and
  `setContent { App() }`. All screens are Compose; no Fragments, no XML layouts.
- `TabalaApplication` starts Koin once:

```kotlin
class TabalaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@TabalaApplication)
            modules(sharedModules + androidModule)
        }
    }
}
```

- Platform bindings that need `Context` live in an `androidModule` in `androidMain` and use
  `androidContext()`. ViewModels and repositories never receive `Context` directly.
- Handle insets with `Modifier.safeDrawingPadding()` / `WindowInsets` in shared UI — edge-to-edge is
  the default.
- Back navigation goes through Navigation Compose (predictive back is supported); use `BackHandler`
  only for in-screen state (e.g. closing a sheet).

## Android specifics

- Permissions and activity results: `rememberLauncherForActivityResult` inside an `androidMain`
  composable exposed to common code through expect/actual.
- Strings, plurals and images come from Compose Multiplatform resources (`composeResources/`),
  not `res/values` — `res/` in `:app:androidApp` is only for launcher icons, themes and manifest needs.
- Keep `minSdk` / `targetSdk` from `gradle/libs.versions.toml`; do not hardcode SDK levels in modules.
- Release builds: enable R8 (`isMinifyEnabled = true`) with keep rules for kotlinx.serialization
  before publishing; check the app still logs in and calls the API in a release build.
- The Android app is **out of v1 scope**: do not add Android-only features unless a spec asks for
  them, but keep shared code Android-ready (no web-only assumptions in `commonMain`).
