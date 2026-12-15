# Compose UI (Compose Multiplatform)

Applies to `app/shared/src/commonMain/**/ui/**/*.kt`.

- 100% Compose + Material 3 in `commonMain`; no XML screens, no platform-specific screens unless a
  spec requires them.
- **State hoisting**: composables take state and callbacks; the source of truth is the ViewModel or
  the parent.
- Reuse shared components and the theme before writing new UI.
- New ViewModels live in `ui/<feature>/` next to the screen.
- Add `@Preview` for new visual components (previews work from `commonMain` in Android Studio);
  use inline preview data only — no Koin, no `HttpClient`, no repositories in previews.
- `Modifier` is the first optional parameter, defaulting to `Modifier`.
- No business logic in composables; delegate to the ViewModel or to pure, testable functions.
- **All user-visible copy** goes through Compose resources: `stringResource(Res.string.x)` with
  `composeResources/values` (Valencian, default), `values-es` and `values-en` kept in parity.
  Enum labels come from `:core` `enumLabels`. No hardcoded strings except in previews.
- **Overlays in dedicated composables** — dialogs, bottom sheets and menus get their own composable.
  The parent holds the boolean and wraps with `if (showOverlay) { ... }`; the overlay renders UI only
  (no `visible` parameter, no `if (!visible) return`).
- Keep parent composables focused on the main hierarchy; do not mix row + expansion + dialog in one
  huge block.
- Get ViewModels with `koinViewModel()` at the screen (route) level and pass state + callbacks down.

```kotlin
@Composable
fun MemberRow(member: MemberUi, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showDeleteConfirm) {
        MemberDeleteConfirmDialog(
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                onDelete()
            }
        )
    }
    // main row content
}

@Composable
private fun MemberDeleteConfirmDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, /* ... */)
}
```
