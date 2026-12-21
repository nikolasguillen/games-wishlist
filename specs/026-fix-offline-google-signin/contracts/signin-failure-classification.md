# Contract: Offline Fallback for Sign-in Failures (`:core:cloud`)

Internal to `:core:cloud`. No public signature changes: `CloudAuth`, `PlatformProviderAuth` and `CloudException` keep
their current shape (`specs/010-kmp-migration/contracts/platform-contracts.md`).

## The rule (`commonMain/.../error/ConnectivityFallback.kt`)

```kotlin
/**
 * A failure nothing classified, met while the device is offline, is reported as a connectivity failure:
 * returns CloudException.Connectivity(cause = this) when !isOnline and this is unexplained,
 * and this otherwise.
 */
internal fun Throwable.reclassifyWhenOffline(isOnline: Boolean): Throwable
```

The body is illustrative; tasks and implementation decide it. The behaviour is fixed:

| Input failure | `isOnline = true` | `isOnline = false` |
|---|---|---|
| `CloudException.Unknown` | same instance | `Connectivity`, cause = input |
| Not a `CloudException` (unclassified) | same instance | `Connectivity`, cause = input |
| `CloudException.Connectivity` | same instance | same instance |
| `SignInCancelled`, `NoAccount`, `Timeout`, `Unauthenticated`, `RecentLoginRequired`, `CredentialCollision`, `CredentialAlreadyLinked` | same instance | same instance |

- The caller rethrows `CancellationException` before calling the rule; the rule is never given one.
- The rule is pure: no I/O, no clock, no platform type.

## Where it applies (`androidMain/.../AndroidProviderAuth.kt`)

- `signIn(onAccountPicked)` and `reauthenticate(onAccountPicked)`: any failure of either step (Credential Manager,
  then Firebase) goes through `CancellationException` rethrow → `toCloudException()` → `reclassifyWhenOffline(isOnline)`,
  and the result is thrown.
- `isOnline` is read once, when the failure is caught, as "an active network with `INTERNET` and `VALIDATED`" (the same
  test as `NetworkStatusProviderImpl`).
- `revokeApple` and `clearProviderState` are not wrapped.

## Guarantees to callers

- Offline, an unexplained failure leaves `signIn` and `reauthenticate` only as `CloudException.Connectivity`. Online,
  every failure leaves exactly as today: `FirebaseCloudAuth.guard` runs `toCloudException()`, which passes an
  unclassified exception through unchanged, and `:core:data` maps it to `RepositoryError.Unknown`. This fix does not
  touch that online path.
- `:core:data` needs no change: `Connectivity` → `RepositoryError.NoNetwork` already.
