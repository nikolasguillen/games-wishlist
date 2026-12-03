# Data Model: Sign-in Step in the Welcome Flow

Nothing is persisted that is not persisted today. There is no entity, no Room change and no `:core:model` change. The
types below are navigation and UI-layer state.

## `OnboardingRoute` (`:core:navigation`, changed)

| Field | Type | Notes |
|---|---|---|
| `firstLaunch` | `Boolean` | `true` when the flow is the app's start destination; `false` when replayed from Settings. No default. |

Changes from `data object` to `@Serializable data class`. Registration in `GameNavSavedStateConfiguration` unchanged.

## `OnboardingPage` (`feature/onboarding/model`, changed)

Adds `data object SignIn`, documented as "Signs in to the cloud backup. First launch only; the last page."

`buildOnboardingPages(firstLaunch, requiresRuntimePermission, canDeliver)`:

| `firstLaunch` | Result |
|---|---|
| `true` | Welcome, Discover, Lists, Radar, Platforms, [Reminders], **SignIn** |
| `false` | Welcome, Discover, Lists, Radar, Platforms, [Reminders] (today's list) |

`SignIn.toInfoUiModel()` returns `null` (its content depends on the step, like `Reminders`).

## `SignInStepState` (`feature/onboarding/model`, new)

`@Immutable internal sealed interface`, with its implementations in the same file (the state-file exception).

| Variant | Payload | Page shows | Bottom bar |
|---|---|---|---|
| `Idle` | none | explainer + provider button | Back; no primary action |
| `InProgress` | none | explainer + provider button with spinner, disabled | Back disabled; paging disabled |
| `Failed` | `message: UiText` | explainer + message + provider button (retry) + "Continue without an account" | Back; no primary action |
| `SignedInWithBackup` | none | "Signed in" headline + restore reminder (Settings → Account & backup) | Back; "Get started" |

### Transitions

```text
Idle ──SignInClicked──▶ InProgress
Failed ──SignInClicked──▶ InProgress
InProgress ──sign-in Failure(SignInCancelled)──▶ Failed(onboarding_sign_in_cancelled)
InProgress ──sign-in Failure(e)──▶ Failed(e.toUiText())
InProgress ──sign-in Success──▶ [CompleteOnboarding] ──backup read──┬─ Success(non-null) ─▶ SignedInWithBackup
                                                                   └─ Success(null) | Failure ─▶ effect Finished
SignedInWithBackup ──FinishClicked──▶ effect Finished
Failed ──ContinueWithoutAccountClicked──▶ [CompleteOnboarding] ─▶ effect Finished
```

`SignInClicked` while `InProgress` or `SignedInWithBackup` is ignored. A cancelled coroutine (ViewModel cleared) leaves
nothing behind, because a `finally` resets the busy guard.

## `OnboardingUiState` (changed)

| New field | Type | Default | Source |
|---|---|---|---|
| `canSkip` | `Boolean` | `true` | `!firstLaunch`, set once in the ViewModel |
| `signInProvider` | `AuthProvider` | `AuthProvider.GOOGLE` | `GetSignInProviderUseCase()` at construction (like `AccountBackupUiState`) |
| `signInStep` | `SignInStepState` | `Idle` | the transitions above |

## `OnboardingUiEvent` (changed)

| New event | Meaning |
|---|---|
| `SignInClicked` | The provider button, which is also the retry after a failure. |
| `ContinueWithoutAccountClicked` | The exit offered only in `Failed`. Completes the flow. |

`SkipClicked` is ignored when `canSkip` is false.

`OnboardingUiEffect` is unchanged: `Finished` still means "recorded as completed; the host decides where to go".

## `OnboardingViewModel` constructor (changed)

```text
OnboardingViewModel(
    firstLaunch: Boolean,                     // new, first: from the route via parametersOf
    getKnownPlatformsUseCase, getSelectedPlatformIdsUseCase, toggleOwnedPlatformUseCase,
    syncPlatformCatalogUseCase, completeOnboardingUseCase,
    signInUseCase: SignInUseCase,             // new
    getSignInProviderUseCase: GetSignInProviderUseCase, // new
    getBackupInfoUseCase: GetBackupInfoUseCase          // new
)
```

`complete()` keeps its single-shot guard. Because a sign-in records completion before the backup read, `complete()` is
split so that recording completion and sending `Finished` are each done at most once.

## Shared UI (`:core:ui`, moved or new)

- `component/ProviderSignInButton.kt`: moved from `feature/settings/components/`, unchanged except that it becomes
  public.
- `mapper/AuthProviderUiMapper.kt`: `fun AuthProvider.toSignInLabelUiText(): UiText`.
- `strings.xml`: `sign_in_continue_with_google`, `sign_in_with_apple` (moved from `feature/settings`).

## Strings (`feature/onboarding` `strings.xml`, new)

`onboarding_sign_in_headline`, `onboarding_sign_in_body` (what the backup gives), `onboarding_sign_in_cancelled`,
`onboarding_continue_without_account`, `onboarding_signed_in_headline`, `onboarding_restore_reminder`. The final
wording is decided at implementation time.
