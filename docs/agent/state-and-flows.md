# State and flows

Applies to ViewModels and `ui/` code in `:app:shared`.

- One `*UiState` data class per screen when state is non-trivial.
- Expose `val uiState: StateFlow<...>`; mutate only via a private `MutableStateFlow` + `update { }`.
- `MutableStateFlow.update` already skips equal values — do not add manual
  `if (state.field == value) state else state.copy(...)` guards.
- User events: `onX()` / `submit()` on the ViewModel, not logic in composables.
- Repositories return `Flow` for observable data and `suspend` functions for one-shot calls; the
  ViewModel combines them in `viewModelScope`.
- Never expose `MutableStateFlow` publicly.
- One-shot side effects (snackbar, navigation): `Channel` / `SharedFlow` with buffer, or UI callbacks.
- Loading and errors are part of `*UiState` (e.g. `isLoading`, `error: UiError?`); map API errors to
  domain errors in the repository, never show raw exceptions.
- Derive booleans in one pass when equivalent; avoid complementary duplicate filters without a
  behavioral reason.

```kotlin
data class MembersUiState(
    val isLoading: Boolean = false,
    val members: List<MemberUi> = emptyList(),
    val error: UiError? = null
)
```
