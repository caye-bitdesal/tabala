# Repositories and HTTP

- HTTP goes through `MuixerangaApi` (Ktor Client + kotlinx.serialization) in `:core`. No Retrofit.
- Repository **interface** in `app/shared/src/commonMain/.../data/`; implementation next to it with
  the `Impl` suffix (`MemberRepository` / `MemberRepositoryImpl`), bound in a Koin module.
- The repository hides the origin (API, in-memory cache, future SQLDelight cache on Android/JVM);
  ViewModels never call `MuixerangaApi` directly.
- `:core` DTOs are the wire contract. Map to UI models in the repository or a mapper when the screen
  needs a different shape; do not duplicate DTOs in `:app:shared`.
- Errors: map the unified error body (`code`, `message`, `fields`) to domain types (`Result`, sealed
  classes). `401` triggers the session refresh flow; `409 version_conflict` is surfaced so the UI can
  offer a reload.
- `suspend` for one-shot calls; `Flow` for observable data (e.g. cache + refresh).
- Web (wasmJs) has no native SQLite: cache in memory only unless a spec defines a storage strategy.
- Fakes for tests live in `commonTest` (`FakeMemberRepository`), and the `HttpClient` can use Ktor
  `MockEngine`.

```kotlin
interface MemberRepository {
    fun observeMembers(): Flow<List<Member>>
    suspend fun refresh(): Result<Unit>
}
```
