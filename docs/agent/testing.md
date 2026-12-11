# Testing

| Change | Test | Location |
|--------|------|----------|
| `:core` DTOs, validation, serialization | Unit | `core/src/commonTest` |
| ViewModel / repository logic | Unit with fakes | `app/shared/src/commonTest` (run as `jvmTest`) |
| Android-only glue | Host test | `app/shared/src/androidHostTest` |
| Non-trivial Compose interaction | UI test | `commonTest` with `runComposeUiTest` or Android/JVM UI tests |
| Server routes, auth, SQL | Integration | `server/src/test` (`testApplication`) |

- Use `kotlin-test`, `kotlinx-coroutines-test` (`runTest`) and Turbine for flows.
- Fakes over mocks: `Fake*Repository` in `commonTest`; Ktor `MockEngine` for `MuixerangaApi`.
- Koin in tests: `startKoin { modules(testModule) }` / `stopKoin()`.
- Do not add trivial wiring-only tests.

```bash
./gradlew :core:jvmTest :app:shared:jvmTest :server:test
```
