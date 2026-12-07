# Quickstart: Validating Continuous Automatic Backup

How to prove the feature works, end to end. The rules behind each check are in [data-model.md](data-model.md) and
[contracts/auto-backup-contracts.md](contracts/auto-backup-contracts.md). The design decisions are in
[research.md](research.md).

## 1. Prerequisites

- A Firebase project configured as in `specs/016-cloud-backup-restore/quickstart.md` §1 (`google-services.json`,
  `GoogleService-Info.plist`, and the desktop keys in `local.properties`).
- Two test accounts: **A**, with an existing backup of at least 50 games, and **B**, with no backup.
- **Availability on.** It is off in the committed `gradle.properties`. Turn it on for the build:
  - Windows: `.\gradlew.bat :androidApp:assembleDebug -Pquestlog.autoBackupAvailable=true`
  - macOS: `./gradlew :androidApp:assembleDebug -Pquestlog.autoBackupAvailable=true`
  - Xcode and desktop builds: put `questlog.autoBackupAvailable=true` in `~/.gradle/gradle.properties`, so every
    Gradle invocation sees it.
- To watch the cloud side, open the Firestore console on `users/{uid}`. The manifest's `createdAtEpochMillis` and
  `snapshotId` change with every backup.

## 2. Automated checks (every commit)

| Command (Windows: `.\gradlew.bat`) | Covers |
|---|---|
| `./gradlew :core:data:testAndroidHostTest --console=plain -q` | `UserDataFingerprintTest`, `BackupRepositoryImplTest` (the automatic backup and the record/pairing cases), `AutoBackupCoordinatorTest` (virtual time), `AutoBackupPreferenceStoreImplTest`, `BackupSyncStateStoreTest` |
| `./gradlew :feature:settings:testAndroidHostTest --console=plain -q` | `AccountBackupViewModelTest`: the switch, the consent dialog, the status mapping, the last-backup update |
| `./gradlew :shared:testAndroidHostTest --console=plain -q` | `KoinGraphTest` |
| `./gradlew :shared:desktopTest --console=plain -q` | `DesktopKoinGraphTest` |
| `./gradlew test` | Everything above, plus every existing suite |
| `./gradlew :androidApp:assembleDebug` | DI wiring and the Android build, once with the flag off and once with it on |
| `./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 -q` + `xcodebuild …` | The iOS build (Mac only; record as not run on Windows) |

## 3. Manual scenarios (Android first, then iOS and desktop)

Run each one on Android. Record iOS and desktop results separately, and mark a row "not run" until it is.

| # | Scenario (spec) | Steps | Expected |
|---|---|---|---|
| 1 | Flag off (FR-022) | Build without the property, sign in as B | No switch and no status in Account & backup. The signed-out explainer is the old one. Changes make no backup. |
| 2 | Consent (FR-023, US4 §7) | Flag on, signed in as B, turn the switch on | The dialog appears. Cancel → switch off, no backup. On again → dialog, Turn on → switch on. Off and on again → no dialog. |
| 3 | First backup on turn-on (FR-001a, US5 §3) | B has no backup, the device has 3 saved games, turn the switch on | "Saving…", then "Up to date" within about 10 s. The Firestore manifest exists with 3 games. |
| 4 | A change reaches the cloud (US1, SC-001) | Add a game to a list, change a status, rename a list, toggle an owned platform | Each one: a new manifest within 15 s, and "Last backup" updates. |
| 5 | Out-of-scope actions (FR-002) | Search, open 5 game details, browse Discover, change the theme | No new manifest for 1 min. The status stays "Up to date". |
| 6 | Burst (US2, SC-002) | Add 20 games, about 2 s apart | Exactly one new manifest, about 5 s after the last one, with all 20. |
| 7 | Ceiling (FR-004) | Keep changing something every 3 s for 2 min | A new manifest about every 60 s, not just at the end. |
| 8 | Offline (US3 §1, SC-003) | Airplane mode, make a change, wait 15 s, airplane mode off | "Waiting for a connection" while offline, with no dialog or snackbar. Backed up within 30 s of the connection returning. |
| 9 | Closed with a pending change (FR-013) | Airplane mode, make a change, force-stop the app, airplane mode off, open the app | Backed up shortly after opening, with no further change. |
| 10 | New device never wipes A (US5, SC-004) | Fresh install, sign in as A in Settings (not the welcome step), switch on, add one game | "Paused: this account already has a backup…". The manifest is unchanged and still holds 50 games. |
| 11 | Pairing by restore (US5 §2) | From row 10: Restore, then add a game | The status becomes active. A new manifest holds the 50 games + 1. |
| 12 | Pairing by manual backup (US5 §2) | Fresh install, sign in as A, switch on, tap Back up now and confirm if asked | Automatic backups resume from then on. |
| 13 | Welcome restore pairs (spec 023) | Fresh install, sign in as A on the welcome step (it restores), switch on in Settings, change something | Backed up automatically, with no pause. |
| 14 | Same account again (US5 §6) | From row 11: sign out, sign in as A again, change something | Backed up, with no pause. |
| 15 | Restore elsewhere unpairs (research R4) | From row 14: sign out, sign in as B, Restore B's backup; sign out, sign in as A, change something | "Paused: this account already has a backup…". A's manifest is unchanged. |
| 16 | Empty device (FR-009) | Paired with A, delete every saved game, list and owned platform | No backup. "Paused: nothing on this device to back up yet". The manifest still holds the old data. |
| 17 | Restore makes no backup (FR-006) | Restore A's backup, wait 1 min | No new manifest after the restore. |
| 18 | Manual and automatic together (US4 §3) | Make a change and immediately tap Back up now | Both finish. No error. At most one extra manifest after the manual one. |
| 19 | Switch off (FR-020, SC-008) | Make a change and turn the switch off within 5 s; then change more | No automatic backup. "Back up now" still works. |
| 20 | Sign-out mid-backup (edge case) | With a large collection, make a change and sign out while "Saving…" | No error. The manifest is either the old one or a complete new one. Restore on another device succeeds. |
| 21 | Session expired (US3 §4) | Revoke the user's refresh tokens in the Firebase console, make a change | "Paused: sign in again…". Not retried in a loop: Firestore shows no repeated reads. The data is unchanged. |
| 22 | Account deletion (FR-007) | Switch on, delete the account, make a change | No document under the old uid. No status shown (signed out). |
| 23 | Heavy day (SC-007) | Script or perform 200 changes in bursts over an hour | ≤ 60 manifests written. No visible jank while saving. |

## 4. Recording results

Record each row's result (pass, fail or not run) and the platform in this file's history or in the PR description.
The iOS and desktop rows stay "not run" until they are run on that platform. The Apple sign-in limits in
`docs/tech-debt.md` still apply to iOS.
