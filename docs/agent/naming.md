# Naming

- Use the **shortest name that stays clear** in context.
- **Do not repeat** what the receiver, return type, package or parameters already convey.
- For **extension functions**, the receiver is part of the meaning; the verb is often enough.
- Long suffixes (`Handler`, `Helper`, `Manager`, `Utils`) only when the role is not obvious.
- Platform implementations: `Android*` / `Web*` prefix or the `actual` in the platform source set
  (e.g. `AndroidFilePicker`, `WebFilePicker`), never `*Impl2`.
- **English** names in code, API and database, as `AGENTS.md` requires.

```kotlin
// Redundant — receiver is Event
fun Event.formatEventTitle(): String

// Better
fun Event.formattedTitle(): String
```
