# Kotlin style

- Idiomatic Kotlin: prefer `val`, expressions over statements, extension functions when they clarify.
- Null safety: avoid `!!`; prefer `?.`, `?:`, `requireNotNull` / `checkNotNull` with a message.
- Prefer multiplatform APIs in common code (`kotlinx-datetime`, `kotlinx.serialization`,
  `kotlin.time`) over `java.*`; `java.*` is fine in `:server`, `jvmMain` and `androidMain`.
- Prefer `data class` for immutable models; `sealed class` / `sealed interface` for closed states and
  results.
- Keep functions small and single-purpose; extract only when it reduces real duplication.
- Declare `const val` and file-scoped configuration **right after imports**, before classes and
  composables.
- **Place `const val` where they are used.** Do not move constants to shared files only for the value;
  avoid coupling layers. If the same value appears in unrelated places, duplicate it with a
  context-appropriate name.
- **No magic values** — no hardcoded formats (`"HH:mm"`) or magic numbers in models, ViewModels or UI;
  use named constants.
- **Shared logic** — formatting, date maths and validation used by more than one module belong in
  `:core`; used by several screens only, in a `util` package of `:app:shared`.
- Four-space indent; max line length 120 (`.editorconfig`). No trailing commas unless the file
  already uses them.
- **Code names in English.**
- **Prefer linear flow over guard-clause early returns** — keep the main path in a positive block.
- **No inline `return@` in lambdas** (`?: return@onClick`, `return@launch`); use a positive `if`.
- **Nullable branches — no empty `else`**; use `?.let` / `?.also` or a positive `if`.
- **Purposeful logging** — log errors and non-obvious decisions, not expected no-op paths. Never log
  personal data or tokens.

```kotlin
// Avoid — inline return in lambda
TextButton(onClick = {
    val millis = datePickerState.selectedDateMillis ?: return@TextButton
    onConfirm(millis)
})

// Prefer — positive block
TextButton(onClick = {
    val millis = datePickerState.selectedDateMillis
    if (millis != null) {
        onConfirm(millis)
    }
})
```
