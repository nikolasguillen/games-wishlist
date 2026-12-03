# Research: Sign-in Step in the Welcome Flow

All decisions were checked against the source on `develop` at `b4ccc924`. Revised 2026-12-03 after the owner moved
sign-in to the start of the flow, made the restore automatic, and kept Skip out even for "Continue without an
account".

## R1 — How the flow knows it is a first launch

**Decision**: `OnboardingRoute` becomes `data class OnboardingRoute(val firstLaunch: Boolean)`, with no default.
`QuestLogRoot` starts the back stack with `OnboardingRoute(firstLaunch = true)`. Settings' "Show welcome tour" pushes
`OnboardingRoute(firstLaunch = false)`. The entry provider passes the flag to `OnboardingViewModel` as its first
constructor parameter, through `parametersOf`. `onFinish` in `QuestLogNavDisplay` branches on `key.firstLaunch`
instead of `backStack.size == 1`.

**Rationale**: FR-005 asks for an explicit signal. The constitution's injection rule says a route argument is the
ViewModel's first constructor parameter. The route is serialized, so the flag survives process death on every
platform. There is no default because each of the two call sites must choose. The app is unpublished, so no older
saved `{}` payload has to decode.

**Touches**: `Routes.kt`, `RoutesSerializationTest` (two cases), `QuestLogRoot.kt` (start key; the deep-link check
`firstOrNull() is OnboardingRoute` stays correct), `QuestLogNavDisplay.kt` (the Settings guard becomes
`!is OnboardingRoute`, plus the entry). `GameNavSavedStateConfiguration` needs no change. `KoinGraphTest` already lists
`Boolean::class` in `extraTypes`.

**Alternatives rejected**: reading `GetOnboardingCompletedUseCase` in the ViewModel (infers from a flag this flow
writes, and leaves `onFinish` on `backStack.size`); keeping `backStack.size == 1` (navigation state, not visible to
the ViewModel); two separate routes (one more key, serializer line and entry for a boolean).

## R2 — Page order and which pages exist

**Decision**: `OnboardingPage` gains `data object SignIn`. `buildOnboardingPages` takes `firstLaunch` and
`offerSignIn`. On first launch with no account the order is Welcome, **SignIn**, Discover, Lists, Radar, Platforms,
[Reminders]. A replay, or a first launch that already has an account, omits `SignIn`.

**Rationale**: the owner wants a restored backup to pre-fill the platform step, so sign-in has to come before it.
Page 2, straight after the welcome page, is also where a returning user is most likely to want it.

**Already signed in (FR-014)**: the ViewModel reads `ObserveAccountUseCase().first()` once at construction and builds
the page list only when it has both that value and the device facts the screen reports. This covers a kill after a
sign-in mid-tour: on relaunch the user is signed in, the page is left out, and nothing is restored twice. The owner's
rule that a signed-in user never reaches the first-launch flow holds for the normal path. This is the one gap in it,
and it is cheap to close.

## R3 — Removing Skip on first launch

**Decision**: `OnboardingUiState` gains `canSkip: Boolean`, set once from `!firstLaunch`. The screen draws the Skip
row only when it is true, and keeps the row's height when it is not, so the pages do not shift between launch kinds.
`SkipClicked` is ignored when `canSkip` is false.

**Rationale**: the ViewModel decides, the composable renders (Principle III). The comment at `OnboardingScreen.kt:165`
is rewritten. The override of `009` FR-004 is recorded in this spec (FR-003). The 009 spec stays as history.

## R4 — Sign-in and automatic restore

**Decision**: a `SignInStepState` machine in `OnboardingUiState`:

| State | Meaning |
|---|---|
| `Idle` | Not tried. Explainer and the provider button. |
| `SigningIn` | The provider flow is running. |
| `Restoring` | Signed in, and a backup is being read or restored. |
| `SignInFailed(message)` | The attempt did not sign in. |
| `RestoreFailed(message)` | Signed in, but the backup could not be read or restored. |
| `SignedIn(restored)` | Signed in. `restored` says whether a backup was restored, so the page can word it. |

**Flow**: `SignInClicked` → `SigningIn` → `SignInUseCase()`:
- `Success` → `Restoring` → `GetBackupInfoUseCase()`:
  - `Success(null)` → `SignedIn(restored = false)`;
  - `Success(info)` → `RestoreBackupUseCase()` → `Success` → `SignedIn(restored = true)`;
  - `Failure` at either step → `RestoreFailed(error.toUiText())`.
- `Failure(SignInCancelled)` → `SignInFailed(onboarding_sign_in_cancelled)`. Settings says nothing on a cancel, but here
  the user needs the exit explained, so the cancel gets its own text.
- `Failure(other)` → `SignInFailed(error.toUiText())` (FR-015).

`RestoreRetryClicked` in `RestoreFailed` re-runs the `Restoring` step only (no second sign-in).

**No confirmation (FR-006)**: `AccountBackupViewModel.restore()` asks first only when `HasLocalUserDataUseCase` says the
device has data. On a first launch it has none, so the Settings logic would not ask either. The flow therefore calls
`RestoreBackupUseCase` directly and does not need `HasLocalUserDataUseCase`.

**Recorded as completed only on finish (FR-013)**: `complete()` is unchanged: single-shot, called by `FinishClicked`
and, on a replay, `SkipClicked`. Sign-in and restore no longer touch the completed flag. This supersedes the earlier
draft that recorded completion right after sign-in: with sign-in now second, that would have skipped the remaining
pages after a kill.

**Platform step after a restore (FR-012)**: the picker combines `getSelectedPlatformIdsUseCase()` live, so restored picks
show as selected on their own. `pinnedPlatformIds` was read at construction (empty on first launch), so after a
successful restore the ViewModel sets it to the restored selection, so those rows float to the top as they do on a
replay. **To verify first**: that `BackupRepository.restore()` writes the owned platforms back. `BackupSnapshot` carries
`ownedPlatformIds` and `ownedPlatforms`, but the restore side was not read.

**Busy guard**: copies `AccountBackupViewModel.launchOperation`: refuse while busy, reset in a `finally`, so a
cancellation never leaves the page stuck.

## R5 — The exit, and why it is not a Skip

**Decision**: the page's "Continue without an account" calls a screen-level `onContinue`, which scrolls the pager one
page. It sends no event and records nothing, because it is page navigation, which the screen already owns. It shows in
`Idle`, `SignInFailed` (and labelled "Continue" in `RestoreFailed`, where the user is signed in). It is hidden while
busy and in `SignedIn`, where the bar's "Next" takes over.

**Rationale**: this follows the owner's answers: Skip stays gone, and continuing without an account only advances. Each
spec failure case maps to a state: cancel and errors to `SignInFailed`; a failed restore to `RestoreFailed`; offline to
whatever error the provider raises. It is expected to be `NoNetwork`, but whether Credential Manager and Sign in with
Apple raise `NoNetwork` rather than `Unknown` offline is **unverified**; the quickstart records the real text. A
device without a Google account gives `NoAccountAvailable`.

## R6 — The bottom bar and back handling on the sign-in page

**Decision**: `OnboardingBottomBar` gains `showPrimaryAction`. On the `SignIn` page it is true only in `SignedIn`; on
every other page it is true. While busy, Back is disabled and the pager's user scroll is off. The back handler
(`NavigationBackHandler`) stays enabled while busy but does nothing, so the system gesture cannot pop the whole
screen mid-restore.

**Rationale**: without this, the bar's "Next" would be an unexplained bypass of the sign-in page, which has its own
explained exit. A restore must not be interrupted by paging or back.

## R7 — Sharing the sign-in button

**Decision**: move `ProviderSignInButton` from `feature/settings/components/` to `core/ui/component/` (public). Add
`AuthProvider.toSignInLabelUiText()` in `core/ui/mapper/`, and move the two label strings
(`account_backup_continue_with_google`, `account_backup_sign_in_with_apple`) to `:core:ui` as
`sign_in_continue_with_google` and `sign_in_with_apple`. `AccountBackupScreen` and `BackupCard` use the moved
button; `AccountBackupScreen` also uses the mapper.

**Rationale**: onboarding must not depend on `:feature:settings`. `:core:ui` already depends on `:core:model`. One
home for the provider wording also keeps the Apple branding consistent. Duplicating would drift (Principle IV).

## R8 — Dependencies and module edges

`OnboardingViewModel` gains `firstLaunch` (first), `ObserveAccountUseCase`, `SignInUseCase`,
`GetSignInProviderUseCase`, `GetBackupInfoUseCase` and `RestoreBackupUseCase`. All are in `:core:domain` and already
bound. **No new module and no new edge**: `feature/onboarding` already depends on `:core:domain` and `:core:ui`.

## R9 — Platforms

All code is `commonMain`. The provider differs per platform behind `GetSignInProviderUseCase`. Android (Google) can be
verified here. Desktop (Google through the browser) and iOS need a Mac. Sign in with Apple has never run on a device
(`docs/tech-debt.md`) and fails on the simulator with "Invalid client", which exercises the `SignInFailed` path. The
restore and the pre-filled platform step on iOS cannot be verified until Apple sign-in works on a device.
