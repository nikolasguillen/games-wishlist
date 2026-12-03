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

The ViewModel tests must cover these cases (see [data-model.md](./data-model.md) for the transitions):

| Case | Expected |
|---|---|
| `firstLaunch = true` | pages end with `SignIn`; `canSkip = false`; `SkipClicked` does nothing |
| `firstLaunch = false` | no `SignIn` page; `canSkip = true`; `SkipClicked` completes |
| sign-in success, backup null | completion recorded once, `Finished` sent once |
| sign-in success, backup present | completion recorded, step `SignedInWithBackup`, no `Finished` until `FinishClicked` |
| sign-in success, backup read fails | completion recorded, `Finished` sent |
| sign-in cancelled | step `Failed(onboarding_sign_in_cancelled)`, completion not recorded |
| sign-in fails `NoNetwork` | step `Failed(error_no_network)` |
| `ContinueWithoutAccountClicked` in `Failed` | completion recorded, `Finished` sent |
| double `SignInClicked` | `SignInUseCase` called once |

## Manual scenarios (Android)

| # | Steps | Expected | Spec |
|---|---|---|---|
| 1 | Fresh install, page through | No Skip on any page; last page is the sign-in page after Platforms (and Reminders, if shown) | FR-001, FR-003, SC-002 |
| 2 | On the sign-in page, tap "Continue with Google", pick an account with no backup | Spinner, then the app opens on Search; Settings → Account & backup shows the account | US1, FR-006, SC-005 |
| 3 | Same with an account that has a backup | Page shows the restore reminder; "Get started" opens Search; no data was restored | US4, FR-011 |
| 4 | Tap the provider button, close the Google sheet | Cancel message, provider button, "Continue without an account"; the latter opens Search signed out | US2-1, FR-008 |
| 5 | Airplane mode, tap the provider button | A connection message (record the actual text: `NoNetwork` is unverified, research R5) plus the exit | US2-2, SC-003 |
| 6 | Device without a Google account | `NoAccountAvailable` message plus the exit | US2-3 |
| 7 | Sign in, and with a backup present kill the app on the reminder; relaunch | App opens on Search, not the flow | Edge case |
| 8 | During the spinner, press back or swipe | Nothing happens | FR-007 |
| 9 | Settings → "Show welcome tour" | Skip on every page, no sign-in page; Skip or Get started returns to Settings | US3, FR-004, SC-004 |
| 10 | Back from the sign-in page | Previous page (Reminders or Platforms) | Edge case |
| 11 | Rotate on the `Failed` state | State kept | — |

## Other platforms

| Platform | Command | What to check | Status |
|---|---|---|---|
| iOS simulator | `./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 -q`, then `xcodebuild …` (see `CLAUDE.md`) | Scenarios 1, 4 and 9. Sign in with Apple fails with "Invalid client" on the simulator (`docs/tech-debt.md`), which exercises the `Failed` → continue path. Scenarios 2 and 3 need a device with a paid developer membership. | Not run until run |
| Desktop | `./gradlew :desktopApp:run` | Scenarios 1, 2, 4 and 9 with the browser Google sign-in | Not run until run |
