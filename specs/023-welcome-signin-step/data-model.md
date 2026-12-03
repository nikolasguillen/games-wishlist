# Data Model: Sign-in Step in the Welcome Flow

Nothing new is persisted. There is no entity, no Room change and no `:core:model` change. The types below are
navigation and UI-layer state.

## `OnboardingRoute` (`:core:navigation`, changed)

| Field | Type | Notes |
|---|---|---|
| `firstLaunch` | `Boolean` | `true` when the flow is the start destination; `false` when replayed from Settings. No default. |

Changes from `data object` to `@Serializable data class`. Its line in `GameNavSavedStateConfiguration` is unchanged.

## `OnboardingPage` (`feature/onboarding/model`, changed)

Adds `data object SignIn`: "Signs in to the cloud backup and restores it. First launch only, second page."
`SignIn.toInfoUiModel()` returns `null` (its content depends on the step, like `Reminders`).

`buildOnboardingPages(firstLaunch, offerSignIn, requiresRuntimePermission, canDeliver)`, where `offerSignIn` is
`firstLaunch && no account at start`:

| `offerSignIn` | Result |
|---|---|
| `true` | Welcome, **SignIn**, Discover, Lists, Radar, Platforms, [Reminders] |
| `false` | Welcome, Discover, Lists, Radar, Platforms, [Reminders] (today's list) |

The list is built once, when both the screen's device facts and the account read at start have arrived.

## `SignInStepState` (`feature/onboarding/model`, new)

`@Immutable internal sealed interface`, with its implementations in the same file (the state-file exception).

| Variant | Payload | Page shows | Exit button | Bar "Next" | Back and swipe |
|---|---|---|---|---|---|
| `Idle` | none | explainer, provider button | "Continue without an account" | hidden | enabled |
| `SigningIn` | none | provider button with spinner, disabled | hidden | hidden | **disabled** |
| `Restoring` | none | "Restoring your data" with progress | hidden | hidden | **disabled** |
| `SignInFailed` | `message: UiText` | message, provider button (retry) | "Continue without an account" | hidden | enabled |
| `RestoreFailed` | `message: UiText` | message, "restore later from Settings", "Try again" | "Continue" | hidden | enabled |
| `SignedIn` | `restored: Boolean` | "Signed in" plus "Your data was restored" only if `restored` | hidden | shown | enabled |

### Transitions

```text
Idle | SignInFailed ──SignInClicked──▶ SigningIn
SigningIn ──Failure(SignInCancelled)──▶ SignInFailed(onboarding_sign_in_cancelled)
SigningIn ──Failure(e)──▶ SignInFailed(e.toUiText())
SigningIn ──Success──▶ Restoring ──backup info null──▶ SignedIn(restored = false)
                                  ──backup info present, restore ok──▶ SignedIn(restored = true)   [pin restored platforms]
                                  ──read or restore Failure(e)──▶ RestoreFailed(e.toUiText())
RestoreFailed ──RestoreRetryClicked──▶ Restoring
```

`SignInClicked` and `RestoreRetryClicked` are ignored while `SigningIn` or `Restoring`, and `SignInClicked` is also
ignored in `SignedIn` and `RestoreFailed`. A failed restore leaves the device data untouched (spec FR-011). That is the
repository's existing guarantee, which the plan relies on but does not change.

## `OnboardingUiState` (changed)

| New field | Type | Default | Source |
|---|---|---|---|
| `canSkip` | `Boolean` | `true` | `!firstLaunch`, set once |
| `signInProvider` | `AuthProvider` | `GOOGLE` | `GetSignInProviderUseCase()` at construction |
| `signInStep` | `SignInStepState` | `Idle` | the transitions above |

## `OnboardingUiEvent` (changed)

| New event | Meaning |
|---|---|
| `SignInClicked` | The provider button, and also the retry after a sign-in failure. |
| `RestoreRetryClicked` | "Try again" after a failed restore. Re-runs the restore, not the sign-in. |

`SkipClicked` is ignored when `canSkip` is false. "Continue without an account" sends no event: it is the screen's own
page navigation. `OnboardingUiEffect` is unchanged.

## `OnboardingViewModel` (changed)

```text
OnboardingViewModel(
    firstLaunch: Boolean,                                  // new, first: from the route via parametersOf
    getKnownPlatformsUseCase, getSelectedPlatformIdsUseCase, toggleOwnedPlatformUseCase,
    syncPlatformCatalogUseCase, completeOnboardingUseCase,
    observeAccountUseCase: ObserveAccountUseCase,          // new: read once, to leave the page out when signed in
    signInUseCase: SignInUseCase,                          // new
    getSignInProviderUseCase: GetSignInProviderUseCase,    // new
    getBackupInfoUseCase: GetBackupInfoUseCase,            // new
    restoreBackupUseCase: RestoreBackupUseCase             // new
)
```

`complete()` is unchanged. After a successful restore the ViewModel sets `pinnedPlatformIds` to the restored selection.

## Shared UI (`:core:ui`, moved or new)

- `component/ProviderSignInButton.kt`: moved from `feature/settings/components/`, unchanged except that it is public.
- `mapper/AuthProviderUiMapper.kt`: `fun AuthProvider.toSignInLabelUiText(): UiText`.
- `strings.xml`: `sign_in_continue_with_google`, `sign_in_with_apple`, moved from `feature/settings`.

## Strings (`feature/onboarding`, new)

`onboarding_sign_in_headline`, `onboarding_sign_in_body`, `onboarding_sign_in_cancelled`,
`onboarding_continue_without_account`, `onboarding_continue`, `onboarding_restoring`, `onboarding_signed_in`,
`onboarding_signed_in_restored`, `onboarding_restore_failed_later`, `onboarding_try_again`. Final wording is
decided at implementation time.
