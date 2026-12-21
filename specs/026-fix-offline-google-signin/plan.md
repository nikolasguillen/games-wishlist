# Implementation Plan: Report "No Connection" When the Network Drops During a Google Sign-in

**Branch**: `026-fix-offline-google-signin` | **Date**: 2026-12-21 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/026-fix-offline-google-signin/spec.md`

## Summary

A Google sign-in on Android that fails because the network dropped shows "An unexpected error occurred" instead of
"No internet connection". The Android sign-in has two steps, and only the second already knows about the network:

1. **Credential Manager hands over the account's ID token** (`AndroidProviderAuth.googleCredential()`). Every
   `GetCredentialException` other than a cancel or a missing credential becomes `CloudException.Unknown`, so a network
   failure there reaches the screen as `RepositoryError.Unknown` → `error_unknown`. Credential Manager documents no
   exception type for "offline" (R1), so the type alone cannot tell it apart.
2. **Firebase Auth signs in with that token** (`auth.signInWithCredential`). `FirebaseErrorClassifier` already maps
   `FirebaseNetworkException` and `ERROR_NETWORK_REQUEST_FAILED` to `CloudException.Connectivity`.

The fix asks the device, at the moment of the failure, whether it is online:

- **One pure rule in `:core:cloud`'s `error/`**: a failure that nothing classified, either `CloudException.Unknown` or
  an exception that is not a `CloudException` at all, becomes `CloudException.Connectivity` when the device is
  offline. Every classified failure (cancel, no account, timeout, collision, …) is returned untouched, and so is
  everything when the device is online (R2, R4).
- **`AndroidProviderAuth` applies it around both steps** of `signIn` and `reauthenticate`, reading the connection
  through `ConnectivityManager` with the same "internet and validated" test as `NetworkStatusProviderImpl` (R3, R5).
  The fix therefore does not depend on knowing which of the two steps failed on the Pixel, which no log recorded (R2).
- **Nothing else changes.** `CloudException.Connectivity` already maps to `RepositoryError.NoNetwork` in `:core:data`
  and to `error_no_network` in `:core:ui`, so no repository, ViewModel, string or screen is touched. iOS and desktop
  keep their behaviour (R7).

## Technical Context

**Language/Version**: Kotlin 2.4.20 (JVM toolchain 21; `:core:cloud` compiles to JVM 17, see `core/cloud/CLAUDE.md`).
No Swift change.

**Primary Dependencies**: existing ones only: `androidx.credentials` 1.6.0, `googleid` 1.2.1, GitLive Firebase 2.7.0,
the Android framework's `ConnectivityManager`. No new library, no new module, no new dependency edge.

**Storage**: none. No Room entity, DataStore key, backup format or Firestore rule changes.

**Testing**: JUnit4 in `core/cloud/src/androidHostTest`: a new `ConnectivityFallbackTest` next to the existing
`FirebaseErrorClassifierTest`. It needs no MockK and no coroutines: the rule is a pure function of the failure and an
`isOnline` flag. `RepositoryErrorMapperTest` (`:core:data`) already proves `Connectivity → NoNetwork` and stays as is.

**Target Platform**: Android (minSdk 29). The shared rule compiles for every target but only Android calls it. iOS is
checked by hand on a Mac (quickstart §6), not changed.

**Project Type**: Kotlin Multiplatform mobile app; the change is confined to `:core:cloud`.

**Performance Goals**: none beyond today's. The connection is read once, only on the failure path, from the system's
cached state (no network call).

**Constraints**: the `:core:cloud` contract holds: it throws only `CloudException` subtypes and `CancellationException`,
and `CancellationException` is rethrown before any classification. `commonMain` gets no `android.*` or `java.*` import.

**Scale/Scope**: about four files: one new rule file and its test, an edit to `AndroidProviderAuth`, and one sentence in
`core/cloud/CLAUDE.md`. The backlog entry is deleted when the fix lands.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Result | Why |
|---|---|---|
| I. Module boundaries | Pass | The change stays inside `:core:cloud`. Reading the connection through `NetworkStatusProvider` would add a `:core:cloud → :core:common` edge; it was rejected for that reason (R3). No Credential Manager or Firebase type leaves the module. |
| II. Typed errors | Pass | `:core:cloud` still throws only `CloudException` subtypes; the new outcome is the existing `Connectivity`, which `:core:data` already maps to `NoNetwork`. `CancellationException` is rethrown before the rule runs. The `RepositoryError` set and the mapper are unchanged. |
| III. UI renders | Pass | No UI change. The text comes from the existing `RepositoryError.toUiText()` → `error_no_network`. |
| IV. Reuse | Pass | Reuses `CloudException.Connectivity`, `RepositoryError.NoNetwork`, `error_no_network` and the existing sign-in dialog. The only repetition is the two-capability "online" test (about five lines), kept identical to `NetworkStatusProviderImpl` and cited in KDoc (R3). |
| V. Local verification | Pass | `:core:cloud:compileAndroidMain`, `:core:cloud:testAndroidHostTest`, `./gradlew test`, `:androidApp:assembleDebug`, then the device walkthrough in `quickstart.md`. No pipeline is assumed. |
| KMP rules | Pass | The rule is pure Kotlin in `commonMain`. The connectivity read lives in `androidMain` inside `AndroidProviderAuth`, which implements the listed `PlatformProviderAuth` capability; no new capability or contract. Android builds and passes tests at every step. |
| Persistence / Injection | Pass | No schema change. No Koin change: `AndroidProviderAuth` already receives the `Context` it needs. `KoinGraphTest` is unaffected. |

**Post-design re-check (after Phase 1)**: unchanged, all pass. The design added no file outside `:core:cloud` except
docs, and no type to any public signature.

## Project Structure

### Documentation (this feature)

```text
specs/026-fix-offline-google-signin/
├── plan.md              # This file
├── research.md          # Phase 0: R1–R8
├── data-model.md        # Phase 1: the sign-in failure outcomes (no persisted data)
├── quickstart.md        # Phase 1: commands and the device walkthrough
├── contracts/
│   └── signin-failure-classification.md   # Phase 1: the offline fallback rule and where it applies
├── checklists/
│   └── requirements.md  # from /speckit-specify
└── tasks.md             # Phase 2 (/speckit-tasks, not created here)
```

### Source Code (repository root)

```text
core/cloud/
├── CLAUDE.md                                                     # Errors: one sentence on the offline fallback
└── src/
    ├── commonMain/kotlin/com/nikolasguillen/questlog/core/cloud/error/
    │   └── ConnectivityFallback.kt                               # NEW: Throwable.reclassifyWhenOffline(isOnline)
    ├── androidMain/kotlin/com/nikolasguillen/questlog/core/cloud/
    │   └── AndroidProviderAuth.kt                                # applies the rule around signIn and reauthenticate;
    │                                                             # reads the connection through ConnectivityManager
    └── androidHostTest/kotlin/com/nikolasguillen/questlog/core/cloud/error/
        └── ConnectivityFallbackTest.kt                           # NEW

docs/backlog.md                                                   # delete the bug entry once the fix is verified
```

**Unchanged on purpose**: `FirebaseErrorClassifier.kt`, `FirebaseCloudAuth.kt` (its `guard` passes a `CloudException`
through as is), `CloudException.kt` (no new subtype), `RepositoryErrorMapper.kt`, `ErrorMapper.kt`, `strings.xml`,
`feature/settings`, `iosMain`, `desktopMain`.

**Structure Decision**: a single-module fix in `:core:cloud`. The rule sits in `commonMain/error/` next to the other
classification code because it is platform-neutral and testable on the JVM. Only `androidMain` calls it, because only
Android has an unclassified sign-in step to cover.

## Complexity Tracking

No constitution violation; nothing to justify.

One decision for the owner, easy to undo: the rule is applied to **`reauthenticate`** as well as `signIn`, because both
go through the same `googleCredential()` step. `reauthenticate` is the fresh sign-in before account deletion, so losing
the network there would show the same wrong message. The spec only names sign-in; leaving reauthentication out would mean
removing one wrapper call.
