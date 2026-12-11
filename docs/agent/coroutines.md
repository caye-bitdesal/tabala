# Coroutines

- Use `viewModelScope` in ViewModels; never `GlobalScope`.
- In Compose UI, collect flows with `collectAsStateWithLifecycle()` on every target.
- Expose state with `StateFlow`; one-shot events with `Channel` / `SharedFlow`.
- Mutate with `MutableStateFlow.update { it.copy(...) }`; no manual equality guards before `update`.
- **Dispatchers per target:** `Dispatchers.IO` does not exist in common code for every target
  (wasmJs). In `commonMain` use `Dispatchers.Default` for CPU work and let Ktor Client handle
  network threading; inject a `CoroutineDispatcher` when a class needs one so tests can replace it.
  `Dispatchers.IO` is fine in `androidMain`, `jvmMain` and `:server`.
- Respect cancellation: check `isActive` in long loops; never swallow `CancellationException`
  (rethrow it when catching `Exception`).
- Never block the main thread: no `runBlocking`, `Thread.sleep` or synchronous I/O in UI code.
- Tests: `runTest` with `StandardTestDispatcher`, `Dispatchers.setMain` / `resetMain` for ViewModels,
  Turbine for Flow assertions.

```kotlin
private val _uiState = MutableStateFlow(CalendarUiState())
val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

init {
    viewModelScope.launch {
        repository.observeEvents(range).collect { events ->
            _uiState.update { it.copy(events = events) }
        }
    }
}
```
