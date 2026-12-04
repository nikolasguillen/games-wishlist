# Quickstart: Validating the Sign-in Step in the Welcome Flow

## Prerequisites

- `local.properties` with the IGDB credentials, and `androidApp/google-services.json` (Firebase config) present.
- An Android emulator or device with a Google account. A second one without a Google account covers `NoAccountAvailable`.
- To reach the first-launch flow again: clear the app's data (`adb shell pm clear com.nikolasguillen.questlog`), or
  uninstall it.

## Automated checks

```bash
./gradlew :core:navigation:testAndroidHostTest --console=plain -q    # RoutesSerializationTest: both firstLaunch values
./gradlew :feature:onboarding:testAndroidHostTest --console=plain -q # OnboardingViewModelTest: pages, Skip, sign-in states
./gradlew :feature:settings:testAndroidHostTest --console=plain -q   # AccountBackupViewModelTest unchanged and green
./gradlew :shared:testAndroidHostTest --console=plain -q             # KoinGraphTest
./gradlew test
./gradlew :androidApp:assembleDebug
```

The ViewModel tests must cover these cases (transitions are in [data-model.md](./data-model.md)):

| Case | Expected |
|---|---|
| `firstLaunch = true`, no account | pages are Welcome, SignIn, Discover, Lists, Radar, Platforms; `canSkip = false`; `SkipClicked` does nothing |
| `firstLaunch = true`, already signed in | no `SignIn` page |
| `firstLaunch = false` | no `SignIn` page; `canSkip = true`; `SkipClicked` completes |
| sign-in success, no backup | `SignedIn(restored = false)`; `RestoreBackupUseCase` never called; completion not recorded |
| sign-in success, backup present | `RestoreBackupUseCase` called once with no confirmation; `SignedIn(restored = true)`; pinned platforms updated |
| sign-in success, backup read fails | `RestoreFailed(message)`; restore not called |
| restore fails | `RestoreFailed(message)`; `RestoreRetryClicked` re-runs the restore, not the sign-in |
| sign-in cancelled | `SignInFailed(onboarding_sign_in_cancelled)` |
| sign-in fails `NoNetwork` | `SignInFailed(error_no_network)` |
| double `SignInClicked` | `SignInUseCase` called once |
| sign-in or restore completes | `CompleteOnboardingUseCase` is **not** called; only `FinishClicked` calls it, once |

## Manual scenarios (Android)

| # | Steps | Expected | Spec |
|---|---|---|---|
| 1 | Fresh install, page through | Sign-in is page 2; no Skip on any page | FR-001, FR-003, SC-002 |
| 2 | Page 2: sign in with an account that has a backup | Spinner, "Restoring", then "Signed in, your data was restored"; the platform step shows the backed-up picks | US1, FR-006, FR-012, SC-005 |
| 3 | Sign in with an account with no backup | "Signed in", no mention of restoring; finish the tour; Settings shows the account | US2, FR-007, SC-006 |
| 4 | Provider button, close the Google sheet | Cancel message, provider button, "Continue without an account"; continuing opens page 3 and the tour runs to its end | US3, FR-009, FR-010 |
| 5 | Airplane mode, tap the provider button | A connection message (record the actual text: `NoNetwork` is unverified, research R5) plus both actions | US3-4, SC-003 |
| 6 | Device with no Google account | `NoAccountAvailable` message plus both actions | US3 |
| 7 | Make the restore fail (airplane mode just after the account picker) | "Could not restore", the Settings pointer, "Try again", "Continue"; device data unchanged | US3-5, FR-011 |
| 8 | During the spinner or restore: back, swipe, system back | Nothing happens | FR-008 |
| 9 | Sign in, kill the app on page 3, relaunch | Flow starts again, sign-in page left out, nothing restored twice | Edge case, FR-014 |
| 10 | Go back to page 2 after signing in | Signed-in state, no second sign-in | Edge case |
| 11 | Settings → "Show welcome tour" | Skip on every page, no sign-in page; Skip or Get started returns to Settings | US4, FR-004, SC-004 |
| 12 | Kill during sign-in or restore, relaunch | Flow starts at page 1; completion was not recorded | Edge case, FR-013 |

### Results (Android, 2026-12-05)

Run by the owner on Android. All scenarios passed except scenario 6, which was left out of scope.

| # | Result |
|---|---|
| 1–4, 7–12 | Passed |
| 5 | Passed. The offline sign-in shows the `NoNetwork` text, "No internet connection. Check your network and try again." |
| 6 | Not run: out of scope |

## Other platforms

| Platform | Command | What to check | Status |
|---|---|---|---|
| iOS simulator | `./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 -q`, then `xcodebuild …` (see `CLAUDE.md`) | Scenarios 1, 4 and 11. Sign in with Apple fails with "Invalid client" on the simulator (`docs/tech-debt.md`), which exercises the `Failed` → continue path. Scenarios 2, 3 and 7 (and so the restore and the pre-filled platform step) need a device with a paid developer membership. | Not run (only the framework build passed) |
| Desktop | `./gradlew :desktopApp:run` | Scenarios 1, 2, 4 and 11 with the browser Google sign-in | Not run (only `:desktopApp:compileKotlin` passed) |
