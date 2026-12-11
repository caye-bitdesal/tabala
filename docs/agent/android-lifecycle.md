# Android lifecycle (KMP)

- **Single-Activity** app: navigation in a Compose `NavHost` (Navigation Compose 2, multiplatform),
  not multiple Activities.
- Screen state lives in the **ViewModel** (`androidx.lifecycle.ViewModel` from the JetBrains
  multiplatform artifact), not in composables — except ephemeral UI state (scroll, animation, text
  field focus).
- Use the right Compose effect:
  - `LaunchedEffect(key)` — suspend work tied to a key
  - `DisposableEffect(key)` — subscribe/unsubscribe, listeners
  - `rememberUpdatedState` — stable callbacks inside effects
- Do not navigate as a side effect inside unrelated composables; use callbacks or ViewModel events.
- ViewModels survive configuration changes; never store `Context`, `View`, `Activity` or any
  platform object in them. Inject an interface instead.
- Collect with `collectAsStateWithLifecycle()` in **all** targets (it is available in common code via
  `org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose`), so collection stops in the background.
- Process death: in-memory state is gone. Keep small screen arguments in `SavedStateHandle`
  (navigation arguments, selected tab, draft ids); the server is the source of truth for data, so
  reload it from the repository.
- The access token is kept in memory only; after process death the app restores the session with the
  refresh token flow defined in `platform-server-auth`.

```kotlin
val uiState by viewModel.uiState.collectAsStateWithLifecycle()
```
