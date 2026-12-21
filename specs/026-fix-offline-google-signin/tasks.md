---

description: "Task list for reporting no connection when the network drops during a Google sign-in"
---

# Tasks: Report "No Connection" When the Network Drops During a Google Sign-in

**Input**: Design documents from `specs/026-fix-offline-google-signin/`

**Prerequisites**: plan.md, spec.md, research.md (R1–R8), data-model.md, contracts/signin-failure-classification.md,
quickstart.md

**Tests**: included. FR-007 asks for automated tests of the no-connection and unexpected-error outcomes, and the
constitution (Principle V) wants a JVM test for new error-mapping logic. They need no device, no MockK and no
coroutines: the rule is a pure function.

**Organization**: grouped by user story. Both stories are P1 and both rest on the one rule written in Phase 2.
- **US1** wires the rule into the Android sign-in and proves the bug is gone.
- **US2** pins down that every other outcome (cancel, no account, timeout, a real unexpected error) is unchanged. It adds
  tests and a device check only; there is no extra production code, because the rule already leaves those outcomes alone.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependency on an incomplete task)
- **[Story]**: US1 or US2, from `spec.md`
- All paths are repo-relative. Abbreviations used below:
  - `CLOUD_COMMON` = `core/cloud/src/commonMain/kotlin/com/nikolasguillen/questlog/core/cloud`
  - `CLOUD_ANDROID` = `core/cloud/src/androidMain/kotlin/com/nikolasguillen/questlog/core/cloud`
  - `CLOUD_TEST` = `core/cloud/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/cloud`
- Windows: use `.\gradlew.bat` where a command says `./gradlew`.

## Rules that apply to every task

- **The change stays inside `:core:cloud`** (plus docs). No new module, dependency, Koin binding, string or screen. If a
  task seems to need one, stop and say so.
- **`:core:cloud` throws only `CloudException` subtypes and `CancellationException`**, and `CancellationException` is
  always rethrown before any classification (`core/cloud/CLAUDE.md`).
- **`commonMain` never imports `android.*` or `java.*`.** The connectivity read lives in `androidMain`.
- **No new `CloudException` subtype**: the offline outcome is the existing `Connectivity`, which `:core:data` already
  maps to `RepositoryError.NoNetwork` (nothing outside `:core:cloud` changes).
- **Android must build and `./gradlew test` must pass at every checkpoint.** Never delete or weaken a test.
- **Do not commit.** The owner reviews and approves each commit (`CLAUDE.md`, "Git"). Each checkpoint is a natural
  commit point to propose, in `type(scope): subject` form.
- Comments and KDoc are in English and explain *why*, in the style of the surrounding code.

---

## Phase 1: Setup

No setup: no new module, dependency, plugin, flag or schema (plan, Technical Context).

---

## Phase 2: Foundational (blocks both stories)

**Purpose**: the one pure rule both stories depend on. Nothing calls it yet, so this phase changes no behaviour.

- [X] T001 Create `CLOUD_COMMON/error/ConnectivityFallback.kt` with
  `internal fun Throwable.reclassifyWhenOffline(isOnline: Boolean): Throwable`, following
  `contracts/signin-failure-classification.md`:
  - when `isOnline` is `true`, return `this`;
  - when `isOnline` is `false` and the receiver is a `CloudException.Unknown` **or is not a `CloudException` at all**,
    return `CloudException.Connectivity(message, cause = this)`, with a short message such as
    `"Offline: ${this::class.simpleName}"` (no `java.*`, so no `javaClass`);
  - in every other case (any other `CloudException`, including `Connectivity` itself) return `this`, the same instance.
  - KDoc, in English, says why: Credential Manager documents no exception type for "offline" (research R1), so the type
    cannot tell a network failure from any other, and the device's connection at the moment of the failure is the signal.
  - The caller rethrows `CancellationException` before this runs; say so in the KDoc and do not handle it here.
  - No Android, Firebase or Credential Manager import: it is pure Kotlin, one function in the file.

**Checkpoint**: `./gradlew :core:cloud:compileAndroidMain --console=plain -q` compiles.

---

## Phase 3: User Story 1 - Losing the connection while signing in tells me it was the connection (P1)

**Goal**: an offline failure at either step of the Android Google sign-in is reported as no connection, and the user
stays signed out and can retry.

**Independent test**: signed out, tap Continue with Google, pick an account, switch on airplane mode within a second:
the dialog shows the no-connection message; switch airplane mode off and sign in again: it completes
(`quickstart.md` §2).

### Tests for User Story 1

- [X] T002 [US1] Create `CLOUD_TEST/error/ConnectivityFallbackTest.kt` (package
  `com.nikolasguillen.questlog.core.cloud.error`, JUnit4, backtick test names, the style of `FirebaseErrorClassifierTest`)
  with the offline cases:
  - a `CloudException.Unknown` with `isOnline = false` becomes a `CloudException.Connectivity` whose `cause` is the
    original;
  - a plain `IllegalStateException` and an `IOException` with `isOnline = false` each become a `CloudException.Connectivity`
    whose `cause` is the original;
  - a `CloudException.Connectivity` with `isOnline = false` comes back as the **same instance**.
  Run `./gradlew :core:cloud:testAndroidHostTest --console=plain -q`: green.

### Implementation for User Story 1

- [X] T003 [P] [US1] In `CLOUD_ANDROID/AndroidProviderAuth.kt`, add `private fun isOnline(): Boolean` that reads the
  connection from the `context` the class already receives:
  - `context.getSystemService(ConnectivityManager::class.java)`; a `null` manager means offline;
  - `activeNetwork` and its `getNetworkCapabilities(...)`; either `null` means offline;
  - online only when the capabilities have **both** `NET_CAPABILITY_INTERNET` and `NET_CAPABILITY_VALIDATED`.
  - KDoc says it is the same test as `NetworkStatusProviderImpl.canReachInternet()` in `:core:common`, repeated here on
    purpose to avoid a `:core:cloud` → `:core:common` edge (research R3, R5). No new permission: `ACCESS_NETWORK_STATE`
    is already in `androidApp/src/main/AndroidManifest.xml`.
- [X] T004 [US1] In `CLOUD_ANDROID/AndroidProviderAuth.kt`, add a private helper
  `private suspend fun <T> withOfflineFallback(block: suspend () -> T): T` that runs `block` and, on an `Exception`:
  rethrows a `CancellationException` untouched, then throws `e.toCloudException().reclassifyWhenOffline(isOnline())`.
  - `toCloudException()` is the `internal` function in `core/cloud/src/mobileMain/.../error/FirebaseErrorClassifier.kt`,
    visible here because `androidMain` is in the `mobile` group.
  - `isOnline()` is read **once, when the failure is caught**, not when the sign-in starts (research R5).
  - A comment says why the whole body is wrapped: it is not known which step failed on the device (research R2).
  Depends on T001 and T003.
- [X] T005 [US1] In `CLOUD_ANDROID/AndroidProviderAuth.kt`, wrap the body of `signIn` and of `reauthenticate` in
  `withOfflineFallback { ... }`, so that both steps of each (`googleCredential()`, then `signInWithCredential` or
  `user.reauthenticate`) are covered. Leave `revokeApple` and `clearProviderState` unwrapped, and keep `googleCredential()`
  as it is: `NoCredentialException` stays `NoAccount` and a cancel stays `SignInCancelled` (research R6). Mind that
  `reauthenticate` returns `AppleGrant?` (`null` for Google). Depends on T004.

**Checkpoint**:
- `./gradlew :core:cloud:compileAndroidMain --console=plain -q` and `./gradlew :core:cloud:testAndroidHostTest --console=plain -q`
  are green.
- `./gradlew :androidApp:assembleDebug` builds.
- Propose a commit: `fix(cloud): report no connection when a Google sign-in fails offline`.

### Device verification for User Story 1 (needs a device; the owner runs it)

- [ ] T006 [US1] Run `quickstart.md` §2 (the bug's own steps, ten times at slightly different moments, then a retry with the
  network back), §3 (network already off before the tap: **record** what the user sees) and §5 (reauthentication before
  account deletion). Expected: the no-connection message each time, still signed out, a retry that signs in without
  restarting the app. If §3 shows "no Google account" while an account is on the device, add an entry to
  `docs/backlog.md` and do not widen this fix.

---

## Phase 4: User Story 2 - Real failures that are not the network keep their own messages (P1)

**Goal**: no outcome other than the network changes: a cancel stays quiet, "no account" stays "no account", and a failure
that is not the network still says "unexpected error".

**Independent test**: online, close the Google sheet without picking (quiet cancel) and sign in on a device with no
Google account (no-account message); the same results as before the fix (`quickstart.md` §4).

### Tests for User Story 2

- [X] T007 [P] [US2] Extend `CLOUD_TEST/error/ConnectivityFallbackTest.kt` (after T002, same file) with the pass-through
  cases, each asserting the **same instance** comes back (`assertSame`):
  - each of `SignInCancelled`, `NoAccount`, `Timeout`, `Unauthenticated`, `RecentLoginRequired`, `CredentialCollision`
    and `CredentialAlreadyLinked`, with `isOnline = false` **and** with `isOnline = true`;
  - a `CloudException.Unknown` and a plain `IllegalStateException` with `isOnline = true`, which is the real unexpected
    error and must stay one (FR-006).
  Run `./gradlew :core:cloud:testAndroidHostTest --console=plain -q`: green.

### Device verification for User Story 2

- [ ] T008 [US2] Run `quickstart.md` §4 online: close the Google sheet without choosing (quiet cancel, no error), sign in
  on a device or emulator with no Google account (the no-account message), and a normal sign-in (succeeds as before).

**Checkpoint**: `./gradlew :core:cloud:testAndroidHostTest --console=plain -q` green. Propose a commit:
`test(cloud): pin the sign-in outcomes the offline fallback must not change`.

---

## Phase 5: Polish and cross-cutting

- [ ] T009 [P] In `core/cloud/CLAUDE.md`, section **Errors**, add one sentence: on Android a sign-in failure nothing
  classified becomes `CloudException.Connectivity` when the device is offline, because Credential Manager names no
  network exception, which is why `AndroidProviderAuth` reads the connection. Keep it an instruction, not a changelog
  (the rules in `CLAUDE.md`, "Directory-specific instructions").
- [ ] T010 Run the full verification: `./gradlew test` (every module's host tests, `KoinGraphTest` included) and
  `./gradlew :androidApp:assembleDebug`. Both green, no test deleted or weakened.
- [ ] T011 iOS check, **Mac only, check and record, do not fix** (`quickstart.md` §6): signed out, Sign in with Apple,
  turn off the network right after confirming. If the message is the unexpected-error one, add an iOS entry to
  `docs/backlog.md`; this feature does not change iOS. Say plainly if it could not be run.
- [ ] T012 Once T006 and T008 pass, delete the entry "Losing the network during a Google sign-in reports an unexpected
  error instead of no connection" from `docs/backlog.md` (`## Bugs`), with no "fixed in" note: the file's own rule.

**Checkpoint**: propose the closing commit(s): `docs(cloud): note the offline sign-in fallback` for T009 and
`docs(docs): drop the offline Google sign-in bug from the backlog` for T012, or one combined `docs:` commit.

---

## Dependencies and execution order

- **Phase 2 (T001)** blocks everything.
- **US1**: T002 and T003 can run in parallel after T001 (different files); T004 needs T001 and T003; T005 needs T004;
  T006 needs T005 and a device.
- **US2**: T007 needs T002 (same file) and nothing in `AndroidProviderAuth`, so it can run any time after T002; T008
  needs T005 and a device.
- **Polish**: T009 can start any time; T010 after T005 and T007; T012 after T006 and T008; T011 needs a Mac and is
  independent.

```text
T001 ─┬─ T002 ──── T007
      └─ T003 ─ T004 ─ T005 ─┬─ T006 ─┐
                             ├─ T008 ─┼─ T012
                             └─ T010  │
T009, T011 (independent)              ┘
```

### Parallel opportunities

- After T001: T002 (test file) and T003 (`isOnline()` in `AndroidProviderAuth`) are in different files.
- T007 (test file) can run alongside T004/T005 (`AndroidProviderAuth`).
- T009 (docs) and T011 (Mac check) are independent of the code.

## Implementation strategy

- **MVP = Phase 2 + US1** (T001–T005): that alone removes the bug on Android. Everything else proves it
  (T006), guards the other outcomes (T007, T008) and closes the paperwork (T009–T012).
- Work in order T001 → T005 and stop at the Phase 3 checkpoint for the owner's commit approval, then add US2's tests, then
  the polish tasks. The device checks (T006, T008) and the Mac check (T011) are the owner's; say which ones were not run
  rather than assuming them.
