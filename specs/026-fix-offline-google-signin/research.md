# Research: Report "No Connection" When the Network Drops During a Google Sign-in

All unknowns from the Technical Context are resolved below. Code references are to `develop` at `9dacb1a3`.

## R1. What Credential Manager throws when the network drops after the account is picked

- **Finding**: undocumented. Credential Manager's troubleshooting guide and the identity samples list cancel
  (`GetCredentialCancellationException`), no credential (`NoCredentialException`), unsupported device, missing provider
  dependency (`GetCredentialCustomException`) and generic `GetCredentialUnknownException` / `GetCredentialInterruptedException`.
  None is a network type, and the guide notes that the error codes changed with Play services 24.40. In
  `AndroidProviderAuth.googleCredential()` (lines 62–73) every exception other than a cancel or a missing credential
  becomes `CloudException.Unknown("Credential Manager failed: ${e.type}")`.
- **Decision**: do not classify by exception type, `type` string or message.
- **Rationale**: an undocumented type, or a message that depends on the Play services version, would make the fix work
  on one device and silently stop working after a Play services update. The device's connection at the moment of the
  failure is a signal the app controls.
- **Alternatives considered**: matching `GetCredentialUnknownException` with a message containing "network" or the Play
  services status code 7 (`NETWORK_ERROR`). Rejected as above. A logcat capture during the quickstart may still record
  the real type (quickstart §2) as a note for the future, but the logic does not depend on it.

## R2. Which of the two sign-in steps failed on the Pixel

- **Finding**: unknown. The app has no logging on Android (the only logger call is in `desktopMain`), and no log was
  captured. The backlog's hypothesis (step 1, Credential Manager) fits the code: step 2 already maps
  `FirebaseNetworkException` and `ERROR_NETWORK_REQUEST_FAILED` to `Connectivity`
  (`FirebaseErrorClassifier.kt:38,55`). But step 2 could still fail offline with something not matched there, which
  would also surface as `RepositoryError.Unknown` (through the `else` branch of `toRepositoryError`).
- **Decision**: apply the fallback around **both** steps of `AndroidProviderAuth.signIn` (and `reauthenticate`, R7),
  after `toCloudException()` has done what it can.
- **Rationale**: the fix then holds whichever step failed, which is what acceptance scenario 4 of Story 1 asks for.
  It also needs no diagnostic build first.
- **Alternatives considered**: fix step 1 only. Rejected: it bets on an unverified hypothesis.

## R3. Where to read the connection

- **Options**:
  - (a) `ConnectivityManager` directly in `androidMain` of `:core:cloud`, using the `Context` that `AndroidProviderAuth`
    already receives.
  - (b) Inject `NetworkStatusProvider` from `:core:common` and read `isOnline.first()`.
  - (c) Check it in `:core:data`'s `AccountRepositoryImpl`, which can already reach `:core:common`.
- **Decision**: (a).
- **Rationale**: (b) adds a `:core:cloud → :core:common` edge, which the rules require to be called out and justified,
  for about five lines; it also turns a synchronous read into collecting a `callbackFlow` that registers and unregisters
  a network callback. (c) would move a failure classification out of `:core:cloud`, against `core/cloud/CLAUDE.md`
  ("`FirebaseErrorClassifier` is where Firebase's codes become those types … A new failure worth telling apart gets its
  own exception here first"). It would also change iOS, where nothing has been observed.
- **Cost**: the "online" test is repeated. It is kept identical to `NetworkStatusProviderImpl.canReachInternet()` and the
  KDoc points to it.

## R4. Shape of the rule

- **Decision**: an `internal` pure extension in `core/cloud/src/commonMain/.../error/ConnectivityFallback.kt`, taking the
  already-classified failure and an `isOnline: Boolean`. It returns `CloudException.Connectivity` (with the original as
  `cause`) when the device is offline and the failure is "unexplained", and the failure itself otherwise. Unexplained
  means `CloudException.Unknown`, or any exception that is not a `CloudException`.
- **Rationale**: the rule is pure, so it is testable on the JVM without Credential Manager, Firebase or a device
  (FR-007). That is the same reason `FirebaseErrorClassifier` takes codes as strings. Keeping every classified outcome
  untouched is what guarantees FR-004, FR-005 and FR-006: a cancel stays quiet, "no account" stays "no account", a
  timeout stays a timeout.
- **`CancellationException`**: the caller rethrows it before the rule runs, as `toCloudException()` already does; the
  rule never sees it.
- **Alternatives considered**: a new `CloudException` subtype. Rejected: `Connectivity` already means exactly this, and a
  new subtype would ripple into the exhaustive mapper in `:core:data` for no new behaviour.

## R5. What "offline" means

- **Decision**: offline is no active network, or one without both `NET_CAPABILITY_INTERNET` and
  `NET_CAPABILITY_VALIDATED`. This is the same test as `NetworkStatusProviderImpl.isOnline`. A missing
  `ConnectivityManager` counts as offline only for this rule's purpose, as in `NetworkStatusProviderImpl`.
- **Rationale**: a captive portal or a network with no route out has `INTERNET` without `VALIDATED`. A sign-in that fails
  there did fail for lack of a connection, so "no connection" is the true message. Using the same test as the rest of the
  app means the Settings screen and the sign-in never disagree about whether the device is online.
- **Timing**: the read happens when the failure arrives, not when the sign-in started. If the connection comes back
  between the failure and the read (a fraction of a second), the old "unexpected error" is shown; the spec accepts this
  ("only a failure that really is a missing connection is reported as one").
- **Permission**: `ACCESS_NETWORK_STATE` is already declared in `androidApp/src/main/AndroidManifest.xml:6`.

## R6. The network is already off before the user taps Continue with Google

- **Finding**: the Google sheet lists accounts stored on the device, so it may open offline and fail after the pick. That
  is the same path as the bug and is covered. If Credential Manager instead reports `NoCredentialException` offline, the
  user sees "No Google account is available", the existing `NoAccount` outcome.
- **Decision**: leave `NoCredentialException → NoAccount` unchanged. The fallback does not touch classified outcomes
  (FR-005). Quickstart §3 records what actually happens. If it turns out to be `NoAccount`, a follow-up goes into
  `docs/backlog.md` rather than widening this fix.
- **Rationale**: reinterpreting "no account" as "no connection" whenever the device is offline would mislead a user who
  really has no Google account, and the spec explicitly keeps that message.

## R7. Scope: reauthentication, iOS, desktop

- **Reauthenticate**: included. `AndroidProviderAuth.reauthenticate` (the fresh sign-in before deleting the account)
  calls the same `googleCredential()` and then `user.reauthenticate(credential)`, so it has the same gap. Wrapping it costs
  one call. This is flagged in the plan for the owner.
- **iOS (Apple)**: unchanged. `IosProviderAuth` has its own bridge outcomes, and no wrong message has been observed
  there. Checking it needs a Mac (quickstart §6); a bug found there goes into `docs/backlog.md`.
- **Desktop**: unchanged. It signs in through `GoogleInstalledAppSignIn` and `RestCloudAuth`, whose errors go through
  `RestErrorMapper`, which already throws `CloudException.Connectivity` (line 73).

## R8. Documentation to update

- `core/cloud/CLAUDE.md`, section **Errors**: one sentence saying that on Android a sign-in failure nothing classified
  becomes `Connectivity` when the device is offline, and that this is why `AndroidProviderAuth` reads the connection.
- `docs/backlog.md`: delete the bug entry once the fix is verified (the file's own rule).
- `specs/010-kmp-migration/contracts/platform-contracts.md`: no change. The `PlatformProviderAuth` signature and its
  Android row are unchanged.

## Sources

- [Troubleshoot common Credential Manager errors](https://developer.android.com/identity/sign-in/credential-manager-troubleshooting-guide)
- [android/identity-samples issue #90](https://github.com/android/identity-samples/issues/90)
- [Implement Sign in with Google](https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation)
