# Quickstart: Restore on Sign-in, with a Choice When the Device Has Data

**Feature**: [spec.md](spec.md) | **Contracts**: [contracts/signin-backup-contracts.md](contracts/signin-backup-contracts.md)

## 1. Prerequisites

- **Firebase**: `google-services.json` (Android) or `GoogleService-Info.plist` (iOS) in place, as for spec 016.
- **Accounts**: three Google accounts.
  - **A** has a backup of a known size. Make it on another device or install: for example 30 games in 4 lists and 2
    owned platforms.
  - **B** has no backup, and must keep having none until row 2 has run.
  - **C** is only used to turn the automatic backup switch on (below), and must have **no backup**. With one, this
    feature would restore it onto the device during the setup. If C ever gets one, delete C's account from Account &
    backup and sign in again: that makes a fresh account with no backup.
- **Automatic backup has two switches**, and the rows that read its status (**Up to date**, **Paused**) need both on:
  - **The build flag** decides whether the feature exists. It is on as committed (`questlog.autoBackupAvailable=true`).
  - **The user switch** in Settings → Account & backup decides whether it runs. It is off by default, asks for consent
    the first time, and is reset to off when the app's data is cleared. It is shown only while signed in, so it cannot
    be turned on before the sign-in under test.
  - It is stored per device and survives a sign-out, so turn it on with account C before the sign-in under test (see
    the clean starting state).
- **A clean starting state** (each row that says "Clean device"):
  1. Clear the app's data (Android: *Settings → Apps → QuestLog → Storage → Clear storage*). Skip the welcome flow's
     sign-in page.
  2. Settings → Account & backup → sign in with **C** → turn on **Automatic backup** and accept the consent dialog →
     sign out.

     Do this on the still-empty device, before adding any data a row asks for. An empty device makes no backup, so C
     stays without one and the device is not paired with A or B.
  3. Add the row's own data, if it asks for any.

  Row 2 (account B) also works with the switch off, and is the only one that does.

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
| 1 | Clean device | Settings → Account & backup → sign in with **A** | Dialog goes from "Signing in" to "Restoring your backup", then says "Your backup is back on this device: 30 games in 4 lists". No question asked. Lists and platforms are on the device. Card shows A's backup. Automatic status: **Up to date** (US1, SC-001). **Timing (SC-007)**: time from the tap on the account in the provider's sheet to the result, then time a manual Restore of the same backup from Account & backup on the same device and network. The first should not exceed the second by more than the sign-in itself, about a second or two |
| 2 | Clean device | Sign in with **B** | "You are signed in." Nothing restored. Automatic backup behaves as today (US3-1) |
| 3 | After row 1 | Sign out, sign in with **A** again | "You are signed in." No dialog, no restore (US3-2, SC-005) |
| 4 | After row 3 | Delete every list but the default and every game, sign out, sign in with **A** | No dialog, no restore: the device is paired (edge case) |
| 5 | Clean device, add 12 games in 3 lists | Sign in with **A** | Choice dialog: Align to cloud first and selected; device side says 12 games, 3 lists, N platforms; cloud side says 30 games, 4 lists and the date. Nothing written yet (US2-1, US2-2) |
| 6 | Row 5's dialog | Tap Overwrite cloud (select only), then tap outside the dialog. Wait about 10 seconds | Nothing changes on either side. Status: **Paused: this account already has a backup** (it may show **Saving…** for a moment first). Manual Restore and Back up still work (US2-6, SC-002) |
| 7 | Row 5's dialog | Press back; then leave the screen; then kill the app with the dialog open | Each time: nothing written, still signed in, still paused (SC-002) |
| 8 | Row 5's dialog | Confirm **Align to cloud** | "Restoring your backup", then 30 games in 4 lists on the device; the 12 local games are gone; the cloud backup is unchanged; status **Up to date**; one later change is backed up by itself (US2-3, US2-5, SC-003) |
| 9 | Row 5 again (re-clean, re-add data). **Run it last**, see below | Wait about 10 seconds on the choice dialog, so the automatic backup behind it reaches **Paused**. Then select and confirm **Overwrite cloud** | "Backing up", then the result with 12 games in 3 lists. Restore on another device and see the 12 games. Once the dialog is closed the status is already **Up to date**, with no further change; without research R8 it would still say **Paused** (US2-4, US2-5) |
| 10 | Clean device | Turn on airplane mode right after picking the account | "You are signed in, but your backup couldn't be checked." with Retry and Close. The device is unchanged. Retry with the network back restores as in row 1 (US4-1) |
| 11 | Row 5's dialog | Go offline, confirm Align to cloud | Restore fails; the 12 local games are still there; Retry with the network back completes it (US4-2, SC-004) |
| 12 | Row 5's dialog | Go offline, confirm Overwrite cloud | Back-up fails; the cloud still holds A's 30-game backup (restore it elsewhere to check); Retry completes it (US4-3) |
| 13 | Row 10's failure | Tap Close | Still signed in; device unpaired; status **Paused** (if A has a backup); manual actions work (US4-5) |
| 14 | Any running step | Tap outside, press back | The progress dialog stays; no second cloud action can start (FR-016) |
| 15 | Fresh install | Welcome flow → sign in with **A** | Unchanged from spec 023: restores without asking (FR-002) |
| 16 | Signed in | Delete account (re-authentication) | No choice dialog, no restore (FR-002) |

**Order**: row 9 replaces A's 30-game backup with the device's 12 games, and rows 1, 5, 8 and 10–12 expect the
original. Run row 9 after all of them, or rebuild A's backup (30 games in 4 lists) before running them again.

Record each row's result here, including the iOS and desktop rows as **not run** until they are.

### Results (2026-12-19)

Android: Pixel 10 Pro, Android 17, debug build of `b7fdd460`, driven over adb. Only one Google account was available,
the owner's own (A), whose backup held 26 games in 2 lists instead of the 30 in 4 above. Rows that would replace
A's real backup or delete the account were skipped at the owner's request.

| # | Result | Notes |
|---|---|---|
| 1 | Pass | "Signing in" → "Restoring your backup" → "Your backup is back on this device: 26 games in 2 lists." No question. Lists and owned platforms back; card shows A's backup; status **Up to date** with no upload. **SC-007**: result 2.8–4.4 s after picking the account, of which the restore itself took about 1.5 s; a manual Restore of the same backup finished within 1.6 s. The difference is the sign-in itself |
| 2 | Not run | Needs a second account with no backup |
| 3 | Pass | "You are signed in." No dialog, no restore |
| 4 | Not run | Needs every one of A's 26 real games and lists deleted by hand. The paired cases are covered by `DecideSignInBackupUseCaseTest` |
| 5 | Pass | Ran with 5 games in 3 lists. Align to cloud first and selected; "Deletes from this device: 5 games, 3 lists and 0 owned platforms." / "…the backup of 26 games and 2 lists made on 18 dic 2026, 13:20." Also checked with 3 games in 1 list ("1 list") |
| 6 | Pass | Selecting Overwrite only moved the selection and relabelled the confirm button; a tap outside closed the dialog with nothing written. Status **Paused: this account already has a backup**. Restore still asks for confirmation (cancelled). Back up now not pressed: it would replace A's real backup |
| 7 | Pass | Back: closed, nothing written, still signed in and paused. Home and return: the dialog is still open, nothing written. Force-stop with the dialog open: after relaunch still signed in, paused, cloud unchanged, no dialog |
| 8 | Pass | Online Align to cloud: "26 games in 2 lists", device holds A's data, status **Up to date**. A later change was backed up by itself (27 games at 19:11); undoing it was backed up too (26 games) |
| 9 | Not run | Replaces A's real backup, and needs a second device to check it |
| 10 | Not run | Three attempts at cutting the network between the end of the sign-in and the check: two were too late (sign-in and check both done), one too early (the sign-in itself failed). The window is under half a second by hand. Covered by `AccountBackupViewModelTest` |
| 11 | Pass | Offline Align: "Your backup couldn't be restored. Nothing on this device was changed. No internet connection." with Retry and Close. Retry with the network back restored 26 games in 2 lists, and the status went from **Paused** to **Up to date** at once (research R8) |
| 12 | Partly run | Offline Overwrite: "This device couldn't be backed up. Your backup in the cloud wasn't changed. No internet connection." with Retry and Close; Close used. The card, read again from the server, still showed the 13:20 backup of 26 games. Retry not run: it would replace A's real backup |
| 13 | Not run | Depends on row 10 |
| 14 | Pass | During the restore started by Retry, back, a tap outside and a tap on Sign out were all ignored; the progress dialog stayed |
| 15 | Pass | Welcome flow sign-in restored without asking ("Your lists, saved games and platforms are back") |
| 16 | Not run | Deletes A's real account and backup |

Seen along the way, outside this feature: a sign-in whose network drops mid-flow reports "An unexpected error occurred"
rather than the no-connection message (spec 016's sign-in mapping).

- **iOS**: not run. No Mac was available, so neither the framework link, `xcodebuild` nor any row ran.
- **Desktop**: not run.
- **SC-006** (walkthrough with at least 5 people): not run.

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
