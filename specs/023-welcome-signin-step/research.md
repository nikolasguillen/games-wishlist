# Research: Sign-in Step in the Welcome Flow

All decisions below were checked against the source on `develop` at `b4ccc924`.

## R1 — How the flow knows it is a first launch

**Decision**: `OnboardingRoute` becomes `data class OnboardingRoute(val firstLaunch: Boolean)`, with no default.
`QuestLogRoot` starts the back stack with `OnboardingRoute(firstLaunch = true)`. Settings' "Show welcome tour" pushes
`OnboardingRoute(firstLaunch = false)`. The entry provider passes the flag to `OnboardingViewModel` as its first
constructor parameter, through `parametersOf`. `onFinish` in `QuestLogNavDisplay` branches on `key.firstLaunch`
instead of `backStack.size == 1`.

**Rationale**: FR-005 asks for an explicit signal. The constitution's injection rule says a route argument becomes the
ViewModel's first constructor parameter. The route is serialized, so the flag survives process death and a restored
back stack on every platform. There is no default because each of the two call sites has to choose. The app is
unpublished, and a package update discards saved instance state, so no older `{}` payload can reach the decoder.

**Touches**: `Routes.kt` (the type), `RoutesSerializationTest` (two round-trip cases instead of one),
`GameNavSavedStateConfiguration` (no change: `subclass(OnboardingRoute::class)` works for a data class too),
`QuestLogRoot.kt` (start key; the deep-link check `firstOrNull() is OnboardingRoute` stays correct),
`QuestLogNavDisplay.kt` (the Settings guard `lastOrNull() != OnboardingRoute` becomes `!is OnboardingRoute`, plus the
entry branch). `KoinGraphTest` already lists `Boolean::class` in `extraTypes`, so the new parameter needs no test change.

**Alternatives considered**:
- *Read `GetOnboardingCompletedUseCase` in the ViewModel* (false means first launch). This needs no route change, but
  the answer is inferred from a stored flag that this same flow writes. It would also leave `onFinish` on
  `backStack.size`, so two different signals would decide one question. Rejected.
- *Keep `backStack.size == 1`*. That is navigation state, which FR-005 rules out, and a ViewModel cannot see it. Rejected.
- *Two routes* (`OnboardingRoute`, `WelcomeTourRoute`). That is one more `NavKey`, one more serializer line and one more
  entry branch, all for a boolean. Rejected.

## R2 — Where the sign-in page sits and when it exists

**Decision**: `OnboardingPage` gains `data object SignIn`. `buildOnboardingPages` gains a `firstLaunch: Boolean`
parameter and appends `SignIn` last only when it is true. On first launch the order is Welcome, Discover, Lists,
Radar, Platforms, [Reminders], SignIn. A replay is unchanged.

**Rationale**: `OnboardingPage` is the closed set of steps, and `buildOnboardingPages` already decides which steps a
launch shows (spec FR-001 and FR-004). The page list is still built once, in `resolveFacts`.

## R3 — Removing Skip on first launch

**Decision**: `OnboardingUiState` gains `canSkip: Boolean`, set from `!firstLaunch` when the ViewModel is built. The
screen draws the Skip row only when `canSkip` is true. `SkipClicked` is ignored when `canSkip` is false, as a defence
in depth.

**Rationale**: The ViewModel decides and the composable renders (Principle III). The comment at
`OnboardingScreen.kt:165`, which cites 009 FR-004, is rewritten: on a replay the promise still holds, and on first
launch the way out is the sign-in page's "Continue without an account" (R5).

**Note**: This deliberately overrides `specs/009-welcome-onboarding/spec.md` FR-004 for first launch only. The 009 spec
is history and is not edited. The override is recorded in this feature's spec (FR-003).

## R4 — The sign-in step's states

**Decision**: a new `SignInStepState` sealed interface in `model/`, held in `OnboardingUiState.signInStep`:

| State | Meaning |
|---|---|
| `Idle` | Not tried yet. Shows the explainer and the provider button. |
| `InProgress` | A sign-in, or the backup check after it, is running. The provider button shows its spinner and is disabled. Back and paging are disabled too. |
| `Failed(message: UiText)` | The last attempt did not sign in. Shows the message, the provider button again (the retry), and "Continue without an account". |
| `SignedInWithBackup` | Signed in, and the account has a backup. Shows the restore reminder. The bottom bar's "Get started" closes the flow. |

There is no "signed in without a backup" state, because that case closes the flow at once.

**Flow**: provider button → `SignInClicked` → `InProgress` → `SignInUseCase()`:
- **Success** → `CompleteOnboardingUseCase()` runs at once, so a process kill from here on never shows the flow again
  (spec edge case: "not asked to sign in again"). Then `GetBackupInfoUseCase()` runs:
  - `Success(non-null)` → `SignedInWithBackup`;
  - `Success(null)` or `Failure` → the `Finished` effect (nothing about restoring is said: FR-011).
- **Failure(`SignInCancelled`)** → `Failed(onboarding_sign_in_cancelled)`. This differs from Settings, which says nothing
  on a cancel. Here a cancel is a moment where the user needs the way out explained (spec US2 scenario 1).
- **Failure(other)** → `Failed(error.toUiText())` (FR-009: the same wording as everywhere else).

`RootViewModel` reads the completed flag once, with `.first()`, so recording it before the flow closes does not swap
the screen.

**Rationale**: The page behaves like `ReminderStepState`, a step with a small state machine of its own, so it gets the
same shape. The single-operation guard copies `AccountBackupViewModel.launchOperation`: a busy check, then a `finally`
reset, so a cancellation never leaves the page stuck `InProgress` (edge case: the app killed or backgrounded mid
sign-in).

**Alternatives considered**: *Always stay on the page after sign-in with a "Signed in" confirmation.* It is uniform,
but it costs every user an extra tap to buy the reminder only some of them need. Rejected in favour of the spec's
FR-006 as updated during planning.

## R5 — The exit when sign-in cannot succeed

**Decision**: "Continue without an account" is a text button that exists only in `Failed`. It sends
`ContinueWithoutAccountClicked`, which calls the same `complete()` as Finish. The provider button stays visible in
`Failed` and is the retry. Its label is the provider's own ("Continue with Google", "Sign in with Apple"), so no
separate "Retry" button competes with it.

**Rationale**: This follows the clarification answer ("Retry + explained continue"), and the exit appears only after an
attempt has failed (FR-008). Each spec case maps to a `Failed` state:
- **Cancelled**: `SignInCancelled`.
- **Offline**: whatever error the provider raises. It is expected to be `NoNetwork`, but whether Credential Manager and
  Sign in with Apple raise `NoNetwork` offline, rather than `Unknown`, is **unverified**. The quickstart checks it, and
  any message still comes with the exit.
- **No provider**: every platform has exactly one `AuthProvider` (Google on Android and desktop, Apple on iOS). "No
  provider available" therefore shows up as a failed attempt (`NoAccountAvailable` on an Android device without a
  Google account, `Unknown` on a build without Firebase config), not as a missing button.

**Alternatives considered**:
- *A separate "Try again" button.* It duplicates the provider button. Rejected.
- *Pre-check connectivity with `NetworkStatusProvider`.* That adds a dependency for a case the attempt already reports.
  Rejected.

## R6 — The bottom bar on the sign-in page

**Decision**: `OnboardingBottomBar` gains `showPrimaryAction: Boolean`. On the `SignIn` page it is false unless the
step is `SignedInWithBackup`. Back stays available unless the step is `InProgress`. The pager's user scroll is also
disabled while `InProgress`. The bar's "Get started" on the last page already sends `FinishClicked`, which is
`complete()`.

**Rationale**: Without this, the last page's "Get started" would be an unexplained bypass of the sign-in. The bar stays
generic, because the screen decides `showPrimaryAction` from state that the ViewModel already owns.

## R7 — Sharing the sign-in button

**Decision**: Move `ProviderSignInButton` from `feature/settings/components/` to `core/ui/component/` (it becomes
public). Add `AuthProvider.toSignInLabelUiText()` in `core/ui/mapper/`. Move the two label strings
(`account_backup_continue_with_google`, `account_backup_sign_in_with_apple`) to `:core:ui`'s `strings.xml` as
`sign_in_continue_with_google` and `sign_in_with_apple`. `AccountBackupScreen` then reads the label through the mapper.

**Rationale**: Onboarding must not depend on `:feature:settings` (module rule). `:core:ui` already depends on
`:core:model` (`RepositoryError.toUiText()`), and its `publicResClass` is on. Both features then show the same provider
wording from one place, which matters for the Apple branding rules. `feature/onboarding` imports the resources as
`CoreUiRes` only if it reads them directly; through the `UiText` mapper it does not need to.

**Alternatives considered**: *Duplicate the button and the strings in onboarding.* Two copies would drift apart.
Constitution IV rejects that.

## R8 — Dependencies and module edges

`OnboardingViewModel` gains `firstLaunch: Boolean` (first), `SignInUseCase`, `GetSignInProviderUseCase` and
`GetBackupInfoUseCase`. All three use cases are in `:core:domain` and are already bound in `DomainKoin`. `ObserveAccountUseCase` is not needed, because the owner states that a signed-in user
never reaches the first-launch flow, and R4's early completion covers the one gap (a kill after signing in).

**No new module and no new dependency edge.** `feature/onboarding` already depends on `:core:domain` and `:core:ui`
through `questlog.kmp.feature`. `:core:ui` gains no edge.

## R9 — Platforms

The code is all `commonMain`. The provider differs per platform, but `GetSignInProviderUseCase` already abstracts it.
Android (Google) is verifiable here. Desktop (Google via the browser) runs on the Mac. iOS (Apple) cannot be verified
end to end, because Sign in with Apple has never run on a device (`docs/tech-debt.md`). On the simulator it fails with
"Invalid client", which conveniently exercises the `Failed` → "Continue without an account" path. The quickstart
records the iOS rows as not run until they are.
