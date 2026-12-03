# Implementation Plan: Sign-in Step in the Welcome Flow

**Branch**: `023-welcome-signin-step` | **Date**: 2026-12-03 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/023-welcome-signin-step/spec.md`

## Summary

On first launch the welcome flow gains a sign-in page as its **second** page, so a restored backup can pre-fill the
platform step. "Skip" disappears from every page. Signing in with an account that has a backup restores it
automatically, with no confirmation and no "start fresh" choice, and the tour carries on. "Continue without an
account" only advances to the next page, so the tour is never cut short. A cancel, an error, being offline or a failed
restore can never block the user. A replay from Settings is unchanged: no sign-in page, and Skip everywhere.

Approach:
- `OnboardingRoute` becomes `data class OnboardingRoute(val firstLaunch: Boolean)`, and the flag is passed to
  `OnboardingViewModel` as its first constructor parameter (R1).
- `OnboardingPage.SignIn` is added by `buildOnboardingPages` after Welcome, on first launch with no account only (R2).
- A `SignInStepState` machine (idle, signing in, restoring, two failures, signed in) lives in `OnboardingUiState`,
  beside `canSkip` and `signInProvider` (R3, R4).
- The flow is recorded as completed only on finish, never by signing in or restoring (R4).
- The bottom bar gets `showPrimaryAction`, and back, swipe and system back are locked while busy (R6).
- `ProviderSignInButton` and the provider labels move from `:feature:settings` to `:core:ui` (R7).

The flow reuses `SignInUseCase`, `GetSignInProviderUseCase`, `ObserveAccountUseCase`, `GetBackupInfoUseCase` and
`RestoreBackupUseCase`. No new module and no new dependency edge (R8).

## Technical Context

**Language/Version**: Kotlin 2.4.20, Compose Multiplatform 1.12.1 (Material 3, JetBrains 1.12.0-alpha03)

**Primary Dependencies**: existing only. Navigation 3 (`NavKey`, `kotlinx.serialization`), Koin 4.2.2 (`parametersOf`),
the `:core:domain` account and backup use cases, and `:core:ui` (`UiText`, `RepositoryError.toUiText`,
`CustomTextButton`). No new library.

**Storage**: none new. Completion is the existing `CompleteOnboardingUseCase` flag. The restore writes through the
existing `BackupRepository`. Room is untouched and stays at `version = 1`.

**Testing**: JUnit4 + MockK + `kotlinx-coroutines-test` (`StandardTestDispatcher`, `Dispatchers.setMain`):
- `OnboardingViewModelTest` is extended (the constructor changes, plus the cases listed in the quickstart);
- `RoutesSerializationTest` round-trips both flag values;
- `AccountBackupViewModelTest` and `KoinGraphTest` stay green untouched (`Boolean` is already in `extraTypes`).

**Target Platform**: Android (minSdk 29), iOS 16+, desktop (JVM). All new code is in `commonMain`.

**Project Type**: Kotlin Multiplatform mobile and desktop app, modular.

**Performance Goals**: one account read at flow start; no network call until the user taps sign-in. After a
successful sign-in a backup-info read and, if there is a backup, a restore run behind a visible progress state.

**Constraints**: the user is never trapped and the tour is never cut short (FR-009, FR-010, SC-003). A failed restore
leaves the device data as it was (FR-011). Replay behaviour is unchanged (FR-004).

**Scale/Scope**: 1 route, 1 page, 1 state machine, about 10 strings, 1 moved component plus 1 mapper. Five modules are
touched: `:core:navigation`, `:core:ui`, `:feature:onboarding`, `:feature:settings`, and the wiring in `:shared`.

## Constitution Check

*Pre-research, then re-checked after Phase 1. Both pass.*

| Principle | Check | Result |
|---|---|---|
| **I. Module boundaries** | `feature/onboarding` uses only `:core:domain` use cases (account, backup) and `:core:ui`, and never `:feature:settings` (the shared button moves to `:core:ui`). `:core:ui → :core:model` already exists. The route changes in the three places the rule names: `Routes.kt`, `GameNavSavedStateConfiguration` (its line still fits) and the `entryProvider`. No new module or edge. | ✅ |
| **II. Typed errors** | Sign-in and backup failures arrive as `AppResult.Failure(RepositoryError)`. Sign-in, backup-read and restore failures render through `RepositoryError.toUiText()`, except `SignInCancelled`, whose generic mapping is `error_unknown`, so it gets an onboarding `UiText` that explains the exit. `CancellationException` is not caught by the busy-guard's `finally`. | ✅ |
| **III. UI renders** | The ViewModel decides the pages, `canSkip`, the sign-in step and when to restore. The composable maps state to visibility (Skip row, exit button, bar primary action, back and paging locks) and emits events through `onEvent`. "Continue without an account" is page navigation, which the screen already owns, so it sends no event. `SignInStepState` is `@Immutable`. Effects stay on the `Channel(BUFFERED)` channel. All text is `UiText` or a string resource. | ✅ |
| **IV. Reuse first** | Reused: `ProviderSignInButton` (moved, not copied), `CustomTextButton`, `LoadingPage`, `MaterialTheme.spacing`, the `launchOperation` guard pattern from `AccountBackupViewModel`, and the `ReminderStepState` page shape. No new repository. No dialog, so `CustomAlertDialog` does not apply. | ✅ |
| **V. Local verification** | Per module `testAndroidHostTest`, `./gradlew test` and `:androidApp:assembleDebug`. iOS and desktop rows in the quickstart are recorded as not run until run. No CI or lint is assumed. | ✅ |
| **Persistence** | No entity, no schema, no version change. | ✅ |
| **Injection** | The route argument is the ViewModel's first constructor parameter, supplied with `parametersOf`. `viewModelOf(::OnboardingViewModel)` is unchanged. No `SavedStateHandle`. | ✅ |
| **KMP** | Everything is in `commonMain`, with no `android.*` or `java.*`. Platform differences stay behind `GetSignInProviderUseCase`. No new platform contract. | ✅ |

**Spec override (not a constitution matter, recorded for the owner)**: FR-003 reverses `specs/009-welcome-onboarding`
FR-004 ("skip from every page") for first launch. The 009 spec stays as history, and the code comment at
`OnboardingScreen.kt:165` is rewritten. The earlier "restore stays out of scope" decision (the backlog entry and the
first draft of this spec) is reversed by the owner: restore is now part of the flow, automatic and without a
confirmation, which is safe because a first launch holds no user data.

**Open check before building**: that `BackupRepository.restore()` writes the owned platforms back. The snapshot holds
them, but the restore side was not read (research R4). If it does not, the platform pre-fill (FR-012) needs a change in
`:core:data` first.

## Project Structure

### Documentation (this feature)

```text
specs/023-welcome-signin-step/
├── spec.md
├── plan.md              # this file
├── research.md          # R1–R9
├── data-model.md        # route, page, step state, UI state, events
├── quickstart.md        # automated and manual validation
├── contracts/
│   └── ui-contract.md   # route, :shared entry, shared button, per-state screen table
├── checklists/
│   └── requirements.md
└── tasks.md             # /speckit-tasks (not created here)
```

### Source Code (repository root)

```text
core/navigation/src/
├── commonMain/.../core/navigation/Routes.kt                         # OnboardingRoute(firstLaunch)
└── androidHostTest/.../RoutesSerializationTest.kt                   # both values

core/ui/src/commonMain/
├── kotlin/.../core/ui/component/ProviderSignInButton.kt             # moved here, public
├── kotlin/.../core/ui/mapper/AuthProviderUiMapper.kt                # new: toSignInLabelUiText()
└── composeResources/values/strings.xml                              # + sign_in_continue_with_google, sign_in_with_apple

feature/settings/src/commonMain/
├── kotlin/.../feature/settings/components/ProviderSignInButton.kt   # deleted
├── kotlin/.../feature/settings/AccountBackupScreen.kt               # reads the moved button and the mapper
├── kotlin/.../feature/settings/components/BackupCard.kt             # import of the moved button
└── composeResources/values/strings.xml                              # − the two label strings

feature/onboarding/src/
├── commonMain/kotlin/.../feature/onboarding/
│   ├── OnboardingViewModel.kt                                       # firstLaunch, account read, sign-in, auto restore, canSkip
│   ├── OnboardingScreen.kt                                          # Skip row by canSkip, SignIn branch, back/swipe lock
│   ├── components/OnboardingBottomBar.kt                            # + showPrimaryAction
│   ├── components/OnboardingSignInPage.kt                           # new, with previews per step
│   ├── mapper/OnboardingPageUiMapper.kt                             # buildOnboardingPages(firstLaunch, …), SignIn → null
│   └── model/{OnboardingPage, OnboardingUiState, OnboardingUiEvent}.kt, SignInStepState.kt (new)
├── commonMain/composeResources/values/strings.xml                   # + about 10 strings
└── androidHostTest/.../OnboardingViewModelTest.kt                   # extended

shared/src/commonMain/kotlin/.../shared/
├── QuestLogRoot.kt                                                  # start key OnboardingRoute(firstLaunch = true)
└── QuestLogNavDisplay.kt                                            # entry with parametersOf, onFinish by key.firstLaunch, replay push
```

**Structure Decision**: the existing modular KMP layout. The feature lives in `feature/onboarding`, the shared
sign-in UI is promoted to `:core:ui`, and the navigation edits stay in `:core:navigation` and `:shared` as the
constitution prescribes.

## Suggested order (each step builds and passes `./gradlew test`)

0. **Check the open item**: read `BackupRepositoryImpl.restore()` and confirm it restores owned platforms. If not,
   fix it in `:core:data` first, with a test.
1. **Move the button and labels to `:core:ui`** and switch Settings to them. A pure refactor, so Settings looks the
   same.
2. **Route flag**: `OnboardingRoute(firstLaunch)`, `RoutesSerializationTest`, `QuestLogRoot`, `QuestLogNavDisplay`. The
   ViewModel takes the flag but does not use it yet.
3. **Skip by `canSkip`** and the page list: `buildOnboardingPages(firstLaunch, offerSignIn, …)`, the account read at
   start, tests for both launch kinds.
4. **Sign-in page**: `OnboardingPage.SignIn`, `SignInStepState`, events, the sign-in and restore logic, the page
   composable, the bar flag, the back and swipe lock, strings and tests.
5. Manual quickstart on Android. iOS and desktop when a Mac session is at hand.

Steps 3 and 4 should land together or back to back: between them a first launch has no Skip and no sign-in page.

## Complexity Tracking

No constitution violations to justify. The only cross-module moves (`ProviderSignInButton` and two strings from
`:feature:settings` to `:core:ui`) follow existing edges, and the restore reuses `BackupRepository` through its
existing use case: no new repository.
