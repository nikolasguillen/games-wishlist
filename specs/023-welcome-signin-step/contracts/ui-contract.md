# UI Contract: Sign-in Step in the Welcome Flow

**Feature**: `023-welcome-signin-step` | **Date**: 2026-12-03

The app exposes no external API. The contract is the set of module boundaries this feature changes: the route, the
`:shared` → `:feature:onboarding` entry point, the shared sign-in button, and what each page shows. Signatures give
the shape only.

## 1. Route (`:core:navigation`)

```kotlin
@Serializable
data class OnboardingRoute(val firstLaunch: Boolean) : GameNavKey
```

| Caller | Value |
|---|---|
| `QuestLogRoot.QuestLogContent` start key, when onboarding is not completed | `OnboardingRoute(firstLaunch = true)` |
| `QuestLogNavDisplay`, Settings `onShowWelcomeTourClick` | `OnboardingRoute(firstLaunch = false)`, guarded by `backStack.lastOrNull() !is OnboardingRoute` |

`RoutesSerializationTest` round-trips both values.

## 2. `:shared` → `:feature:onboarding`

```kotlin
is OnboardingRoute -> NavEntry(key) {
    val vm = koinViewModel<OnboardingViewModel> { parametersOf(key.firstLaunch) }
    OnboardingScreen(
        viewModel = vm,
        onFinish = {
            if (key.firstLaunch) { /* replace the root with SearchRoute, as today */ }
            else { backStack.removeLastOrNull() }
        }
    )
}
```

`OnboardingScreen`'s public signature is unchanged. `viewModelOf(::OnboardingViewModel)` stays as it is in
`ViewModelModule.kt`, because Koin takes the `Boolean` from `parametersOf`.

## 3. Shared sign-in button (`:core:ui`)

```kotlin
// core/ui/component/ProviderSignInButton.kt (moved from feature/settings, now public)
@Composable
fun ProviderSignInButton(label: String, loading: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier)

// core/ui/mapper/AuthProviderUiMapper.kt
fun AuthProvider.toSignInLabelUiText(): UiText   // GOOGLE → sign_in_continue_with_google, APPLE → sign_in_with_apple
```

`AccountBackupScreen.SignedOutContent` switches to both, and Settings looks exactly as it does today.

## 4. Screen behaviour

### Top row (Skip)

| `canSkip` | Shown |
|---|---|
| `true` (replay) | "Skip" on every page, as today |
| `false` (first launch) | Nothing. The row keeps its height, so pages do not shift between launch kinds |

"Continue without an account" is not a Skip: it only scrolls to the next page and records nothing.

### Sign-in page (`OnboardingPage.SignIn`, second page, first launch only)

| `signInStep` | Content | Exit button | Bar "Next" | Back, swipe, system back |
|---|---|---|---|---|
| `Idle` | headline, body, provider button | "Continue without an account" | hidden | enabled |
| `SigningIn` | provider button (spinner, disabled) | hidden | hidden | disabled |
| `Restoring` | progress and "Restoring your data" | hidden | hidden | disabled |
| `SignInFailed(message)` | `message`, provider button (retry) | "Continue without an account" | hidden | enabled |
| `RestoreFailed(message)` | `message`, "restore it later from Settings → Account & backup", "Try again" | "Continue" | hidden | enabled |
| `SignedIn(restored)` | "Signed in", plus "Your data was restored" when `restored` | hidden | shown ("Next") | enabled |

"Disabled" for the system back gesture means the handler stays registered and does nothing, so the screen is not
popped mid-restore.

The provider button label is `signInProvider.toSignInLabelUiText()`. "Try again" sends `RestoreRetryClicked`.

### Platforms page

Shows the restored selection after a successful restore, with those rows floated to the top, as on a replay.

### Other pages

Unchanged. On first launch the last page (Platforms, or Reminders when shown) keeps "Get started", which finishes the
flow and records it as completed.

## 5. Out of contract

- No confirmation, "start fresh" choice or restore button in the flow: sign-in restores automatically (FR-006).
- No new `OnboardingUiEffect`.
- No change to Settings → Account & backup behaviour, beyond reading the moved button and labels.
