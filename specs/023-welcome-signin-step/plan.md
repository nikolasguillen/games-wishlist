# Implementation Plan: Sign-in Step in the Welcome Flow

**Branch**: `023-welcome-signin-step` | **Date**: 2026-12-03 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/023-welcome-signin-step/spec.md`

## Summary

On first launch the welcome flow gains a last page that signs the user in to the cloud backup with the platform's
provider. "Skip" disappears from every page. The way out when sign-in fails (cancelled, an error, offline, no usable
account) is an explained "Continue without an account" next to the provider button, which is the retry. A successful
sign-in records the flow as completed at once. If the account has a backup, the page tells the user it can be restored
from Settings → Account & backup and waits for "Get started". Otherwise the flow closes. A replay from Settings is
unchanged: no sign-in page, and Skip everywhere.

Approach:
- `OnboardingRoute` becomes `data class OnboardingRoute(val firstLaunch: Boolean)`, and the flag is passed to
  `OnboardingViewModel` as its first constructor parameter (R1).
- `OnboardingPage.SignIn` is added and appended by `buildOnboardingPages` on first launch only (R2).
- A `SignInStepState` machine lives in `OnboardingUiState`, along with `canSkip` and `signInProvider` (R3, R4).
- The bottom bar gets a `showPrimaryAction` flag (R6).
- `ProviderSignInButton` and the provider labels move from `:feature:settings` to `:core:ui` (R7).

The flow reuses `SignInUseCase`, `GetSignInProviderUseCase` and `GetBackupInfoUseCase`. No new module and no new
dependency edge (R8).

## Technical Context

**Language/Version**: Kotlin 2.4.20, Compose Multiplatform 1.12.1 (Material 3, JetBrains 1.12.0-alpha03)

**Primary Dependencies**: existing only. Navigation 3 (`NavKey`, `kotlinx.serialization`), Koin 4.2.2 (`parametersOf`),
the `:core:domain` account and backup use cases, and `:core:ui` (`UiText`, `RepositoryError.toUiText`,
`CustomTextButton`). No new library.

**Storage**: none new. Completion is the existing `CompleteOnboardingUseCase` flag. Room is untouched and stays at
`version = 1`.

**Testing**: JUnit4 + MockK + `kotlinx-coroutines-test` (`StandardTestDispatcher`, `Dispatchers.setMain`):
- `OnboardingViewModelTest` is extended (the constructor changes, plus the cases listed in the quickstart);
- `RoutesSerializationTest` round-trips both flag values;
- `AccountBackupViewModelTest` and `KoinGraphTest` stay green untouched (`Boolean` is already in `extraTypes`).

**Target Platform**: Android (minSdk 29), iOS 16+, desktop (JVM). All new code is in `commonMain`.

**Project Type**: Kotlin Multiplatform mobile and desktop app, modular.

**Performance Goals**: no new cost on the pages before sign-in. The sign-in page makes no network call until the user
taps. After a successful sign-in, one backup-info read runs behind the same spinner.

**Constraints**: the user is never trapped (FR-008, SC-003). No restore is started from the flow (FR-011). Replay
behaviour is unchanged (FR-004).

**Scale/Scope**: 1 route, 1 page, 1 state machine, about 6 strings, 1 moved component plus 1 mapper. About 4 modules
are touched: `:core:navigation`, `:core:ui`, `:feature:onboarding`, `:feature:settings`, and the wiring in `:shared`.

## Constitution Check

*Pre-research, then re-checked after Phase 1. Both pass.*

| Principle | Check | Result |
|---|---|---|
| **I. Module boundaries** | `feature/onboarding` uses only `:core:domain` use cases and `:core:ui`, and never `:feature:settings` (the shared button moves to `:core:ui`). `:core:ui → :core:model` already exists. The route changes in the three places the rule names: `Routes.kt`, `GameNavSavedStateConfiguration` (its line still fits) and the `entryProvider`. No new module or edge. | ✅ |
| **II. Typed errors** | Sign-in and backup failures arrive as `AppResult.Failure(RepositoryError)`. Rendering goes through `RepositoryError.toUiText()`, except `SignInCancelled`, which gets an onboarding-specific `UiText` because its generic mapping is `error_unknown` and the flow must explain the exit. | ✅ |
| **III. UI renders** | The ViewModel decides the pages, `canSkip`, the step and when to finish. The composable maps state to visibility (Skip row, bar primary action, back and paging enabled) and emits events through `onEvent`. `SignInStepState` is `@Immutable`. Effects stay on the `Channel(BUFFERED)` channel. All text is `UiText` or a string resource. | ✅ |
| **IV. Reuse first** | Reused: `ProviderSignInButton` (moved, not copied), `CustomTextButton`, `LoadingPage`, `MaterialTheme.spacing`, the `launchOperation` guard pattern from `AccountBackupViewModel`, and the `ReminderStepState` page shape. No new repository. No dialog, so `CustomAlertDialog` does not apply. | ✅ |
| **V. Local verification** | Per module `testAndroidHostTest`, `./gradlew test` and `:androidApp:assembleDebug`. iOS and desktop rows in the quickstart are recorded as not run until run. No CI or lint is assumed. | ✅ |
| **Persistence** | No entity, no schema, no version change. | ✅ |
| **Injection** | The route argument is the ViewModel's first constructor parameter, supplied with `parametersOf`. `viewModelOf(::OnboardingViewModel)` is unchanged. No `SavedStateHandle`. | ✅ |
| **KMP** | Everything is in `commonMain`, with no `android.*` or `java.*`. Platform differences stay behind `GetSignInProviderUseCase`. No new platform contract. | ✅ |

**Spec override (not a constitution matter, recorded for the owner)**: FR-003 reverses `specs/009-welcome-onboarding`
FR-004 ("skip from every page") for first launch. The 009 spec stays as history, and the code comment at
`OnboardingScreen.kt:165` is rewritten. FR-006 and FR-011 were tightened during planning: the restore reminder shows
only when a backup exists, which costs one extra tap in that case (research R4).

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
│   ├── OnboardingViewModel.kt                                       # firstLaunch, sign-in, canSkip, split complete()
│   ├── OnboardingScreen.kt                                          # Skip row by canSkip, SignIn branch, back/paging lock
│   ├── components/OnboardingBottomBar.kt                            # + showPrimaryAction
│   ├── components/OnboardingSignInPage.kt                           # new, with previews per step
│   ├── mapper/OnboardingPageUiMapper.kt                             # buildOnboardingPages(firstLaunch, …), SignIn → null
│   └── model/{OnboardingPage, OnboardingUiState, OnboardingUiEvent}.kt, SignInStepState.kt (new)
├── commonMain/composeResources/values/strings.xml                   # + 6 strings
└── androidHostTest/.../OnboardingViewModelTest.kt                   # extended

shared/src/commonMain/kotlin/.../shared/
├── QuestLogRoot.kt                                                  # start key OnboardingRoute(firstLaunch = true)
└── QuestLogNavDisplay.kt                                            # entry with parametersOf, onFinish by key.firstLaunch, replay push
```

**Structure Decision**: the existing modular KMP layout. The feature lives in `feature/onboarding`, the shared
sign-in UI is promoted to `:core:ui`, and the navigation edits stay in `:core:navigation` and `:shared` as the
constitution prescribes.

## Suggested order (each step builds and passes `./gradlew test`)

1. **Move the button and labels to `:core:ui`** and switch Settings to them. A pure refactor, so Settings looks the
   same.
2. **Route flag**: `OnboardingRoute(firstLaunch)`, `RoutesSerializationTest`, `QuestLogRoot`, `QuestLogNavDisplay`.
   The ViewModel takes the flag but does not use it yet.
3. **Skip by `canSkip`**: the ViewModel and the screen. Tests for both launch kinds.
4. **Sign-in page**: `OnboardingPage.SignIn`, `SignInStepState`, events, ViewModel logic, page composable, bottom bar
   flag, back and paging lock, strings, tests.
5. Manual quickstart on Android. iOS and desktop when a Mac session is at hand.

Steps 3 and 4 can be merged. Until step 4 lands, a build from step 3 has a first-launch flow with no Skip and no
sign-in page. It still finishes through "Get started", so it is shippable but odd. If every commit has to be
user-coherent, merge 3 and 4.

## Complexity Tracking

No constitution violations to justify. The only cross-module moves (`ProviderSignInButton` and two strings from
`:feature:settings` to `:core:ui`) follow existing edges.
