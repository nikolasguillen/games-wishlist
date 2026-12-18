# Quickstart: Restore on Sign-in, with a Choice When the Device Has Data

**Feature**: [spec.md](spec.md) | **Contracts**: [contracts/signin-backup-contracts.md](contracts/signin-backup-contracts.md)

## 1. Prerequisites

- **Firebase**: `google-services.json` (Android) or `GoogleService-Info.plist` (iOS) in place, as for spec 016.
- **Accounts**: two Google accounts.
  - **A** has a backup of a known size. Make it on another device or install: for example 30 games in 4 lists and 2
    owned platforms.
  - **B** has no backup.
- **Automatic backup**: on, as committed (`questlog.autoBackupAvailable=true`).
- **A clean starting state**: clear the app's data (Android: *Settings → Apps → QuestLog → Storage → Clear storage*)
  and skip the welcome flow's sign-in page, so the device starts unpaired.

## 2. Build and test

Windows (PowerShell):

```powershell
.\gradlew.bat :core:domain:testAndroidHostTest --console=plain -q
.\gradlew.bat :core:data:testAndroidHostTest --console=plain -q
.\gradlew.bat :feature:settings:testAndroidHostTest --console=plain -q
.\gradlew.bat test
.\gradlew.bat :shared:desktopTest --console=plain -q
.\gradlew.bat :androidApp:assembleDebug
```

macOS adds the iOS framework and app:

```bash
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 -q
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -sdk iphonesimulator \
  -destination 'generic/platform=iOS Simulator' -derivedDataPath iosApp/build build
```

Expected: every suite green, including `KoinGraphTest` (in `test`) and `DesktopKoinGraphTest` (in `:shared:desktopTest`),
which prove the new use case is bound.

## 3. Manual validation (Android; repeat on iOS and desktop where sign-in works)

| # | Setup | Steps | Expected |
|---|---|---|---|
| 1 | Clean device | Settings → Account & backup → sign in with **A** | Dialog goes from "Signing in" to "Restoring your backup", then says you are signed in and 30 games in 4 lists came back. No question asked. Lists and platforms are on the device. Card shows A's backup. Automatic status: **Up to date** (US1, SC-001) |
| 2 | Clean device | Sign in with **B** | "You are signed in." Nothing restored. Automatic backup behaves as today (US3-1) |
| 3 | After row 1 | Sign out, sign in with **A** again | "You are signed in." No dialog, no restore (US3-2, SC-005) |
| 4 | After row 3 | Delete every list but the default and every game, sign out, sign in with **A** | No dialog, no restore: the device is paired (edge case) |
| 5 | Clean device, add 12 games in 3 lists | Sign in with **A** | Choice dialog: Align to cloud first and selected; device side says 12 games, 3 lists, N platforms; cloud side says 30 games, 4 lists and the date. Nothing written yet (US2-1, US2-2) |
| 6 | Row 5's dialog | Tap Overwrite cloud (select only), then tap outside the dialog | Nothing changes on either side. Status: **Paused: this account already has a backup**. Manual Restore and Back up still work (US2-6, SC-002) |
| 7 | Row 5's dialog | Press back; then leave the screen; then kill the app with the dialog open | Each time: nothing written, still signed in, still paused (SC-002) |
| 8 | Row 5's dialog | Confirm **Align to cloud** | "Restoring your backup", then 30 games in 4 lists on the device; the 12 local games are gone; the cloud backup is unchanged; status **Up to date**; one later change is backed up by itself (US2-3, US2-5, SC-003) |
| 9 | Row 5 again (re-clean, re-add data) | Select and confirm **Overwrite cloud** | "Backing up", then the result with 12 games in 3 lists. Restore on another device and see the 12 games. Status leaves **Paused** at once and shows **Up to date** without another change (US2-4, US2-5, research R8) |
| 10 | Clean device | Turn on airplane mode right after picking the account | "You are signed in, but your backup couldn't be checked." with Retry and Close. The device is unchanged. Retry with the network back restores as in row 1 (US4-1) |
| 11 | Row 5's dialog | Go offline, confirm Align to cloud | Restore fails; the 12 local games are still there; Retry with the network back completes it (US4-2, SC-004) |
| 12 | Row 5's dialog | Go offline, confirm Overwrite cloud | Back-up fails; the cloud still holds A's 30-game backup (restore it elsewhere to check); Retry completes it (US4-3) |
| 13 | Row 10's failure | Tap Close | Still signed in; device unpaired; status **Paused** (if A has a backup); manual actions work (US4-5) |
| 14 | Any running step | Tap outside, press back | The progress dialog stays; no second cloud action can start (FR-016) |
| 15 | Fresh install | Welcome flow → sign in with **A** | Unchanged from spec 023: restores without asking (FR-002) |
| 16 | Signed in | Delete account (re-authentication) | No choice dialog, no restore (FR-002) |

Record each row's result here, including the iOS and desktop rows as **not run** until they are.

## 4. What the automated tests prove

- **`DecideSignInBackupUseCaseTest`**: every row of the precedence table, and that a failure is passed through.
- **`BackupRepositoryImplTest`**:
  - `compareWithCloud()` reports what the cloud, the pairing record and the device each hold.
  - It returns `NotSignedIn` when signed out, and `NoNetwork` offline, with no read of the pairing.
  - It writes nothing, and it waits for a running operation.
- **`AutoBackupCoordinatorTest`**: a manual back-up's record moves **Paused** to **Up to date** with no user change,
  and starts no upload.
- **`AccountBackupViewModelTest`**: each decision leads to the right dialog and use-case calls.
  - Nothing is called before `ConfirmBackupSide`, and `SelectBackupSide` writes nothing.
  - Retry repeats the failed step and never the sign-in; Close and Dismiss call nothing.
  - The card is updated after a success.
