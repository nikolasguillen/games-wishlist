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
| `false` (first launch) | Nothing. The top row keeps its height, so the page content does not shift (the layout stays identical to a replay) |

### Sign-in page (`OnboardingPage.SignIn`, last page, first launch only)

| `signInStep` | Content | Bottom bar primary | Back | Pager swipe |
|---|---|---|---|---|
| `Idle` | headline, body, provider button | hidden | shown | enabled |
| `InProgress` | headline, body, provider button (spinner, disabled) | hidden | disabled | disabled |
| `Failed(message)` | headline, body, `message`, provider button (retry), "Continue without an account" text button | hidden | shown | enabled |
| `SignedInWithBackup` | "Signed in" headline, restore reminder (Settings → Account & backup) | "Get started" → `FinishClicked` | shown | enabled |

The system back gesture follows the Back column. While `InProgress` it does nothing.

The provider button label is `signInProvider.toSignInLabelUiText()`. "Continue without an account" sends
`ContinueWithoutAccountClicked`.

### Other pages

Unchanged, except that on first launch the bottom bar's last-page "Get started" no longer exists on the Reminders page
(Reminders is no longer last), and it shows "Next" instead.

## 5. Out of contract

- No restore action anywhere in the flow (FR-011).
- No new `OnboardingUiEffect`.
- No change to the Settings → Account & backup behaviour, beyond reading the moved button and labels.
