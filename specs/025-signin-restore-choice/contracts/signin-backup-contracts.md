# Contracts: Restore on Sign-in, with a Choice When the Device Has Data

**Feature**: [spec.md](../spec.md) | **Data model**: [data-model.md](../data-model.md)

These are internal contracts between modules. No public API, network endpoint or platform capability changes, so
`specs/010-kmp-migration/contracts/platform-contracts.md` is untouched.

## 1. `BackupRepository` (`:core:domain`, implemented in `:core:data`)

```kotlin
/**
 * What the signed-in account's backup and this device each hold, and whether they have been brought together, read
 * in one go under the same lock as backing up and restoring. Reads only: nothing is written on either side.
 * `NotSignedIn` for a signed-out caller; a network failure is the usual `NoNetwork` / `RequestTimeout`.
 */
suspend fun compareWithCloud(): AppResult<BackupComparison>
```

The implementation in `BackupRepositoryImpl` works as follows:
- **Under `operationLock`**, in this order: `currentUid()` (or `NotSignedIn`); `cloudBackupStore.readManifest(uid)`
  (network, read first so offline fails at once); `backupSyncDao.isPaired(uid)`; `userDataDao.hasUserData()`;
  `userDataDao.readUserDataFingerprintRows()` for the three counts.
- **Errors**: any exception goes through `toRepositoryError()`. `CancellationException` is rethrown.
- **No write**, and no change to `deletingAccountIds`.

`FakeBackupRepository` (`:core:data` tests) gains the member, returning a configurable result.

## 2. `DecideSignInBackupUseCase` (`:core:domain`)

```kotlin
class DecideSignInBackupUseCase(private val backupRepository: BackupRepository) {
    suspend operator fun invoke(): AppResult<SignInBackupDecision>
}
```

| `cloud` | `pairedWithAccount` | `local.hasUserData` | Result |
|---|---|---|---|
| `null` | any | any | `NothingToDo` |
| set | `true` | any | `NothingToDo` |
| set | `false` | `false` | `RestoreWithoutAsking(cloud)` |
| set | `false` | `true` | `AskUser(local, cloud)` |
| `Failure(e)` | | | `Failure(e)` (unchanged) |

Registered with `factoryOf(::DecideSignInBackupUseCase)` in `DomainKoin.kt`.

## 3. `AutoBackupCoordinator` (`:core:data`): one added trigger

While active, a new value from `backupRepository.observeLastBackup()` is sent to the same conflated `triggers` channel
as the invalidations. It leads to `checkPending()`, which sets **Up to date** when the device matches the record just
written, after a manual back-up, a restore, or its own back-up.

Guarantees, unchanged from spec 024: one attempt at a time, the 5 s / 60 s window, no timer retry. The new trigger
never writes by itself: `checkPending()` finds nothing pending right after a record is written.

## 4. `AccountBackupViewModel` (`:feature:settings`)

Constructor: `+ decideSignInBackupUseCase: DecideSignInBackupUseCase` (registered by `viewModelOf`, unchanged line).

| Input | Precondition | Result |
|---|---|---|
| `SignIn` → sign-in `Success` | running `SIGN_IN` | Calls the use case inside the same operation; see the data model's state diagram |
| `SelectBackupSide(side)` | dialog is `ChooseBackupSide` | `selected = side`; no use case call |
| `ConfirmBackupSide` | dialog is `ChooseBackupSide`, no operation running | `ALIGN_TO_CLOUD` → `RestoreBackupUseCase`; `OVERWRITE_CLOUD` → `BackUpUseCase`; each in `launchOperation` with `AccountChange(RESTORE / BACK_UP)` |
| `RetrySignInFollowUp` | dialog is `AccountChange` with `canRetry`, no operation running | `SIGN_IN` → decide again; `RESTORE` → restore again; `BACK_UP` → back up again |
| `DismissDialog` | dialog is `ChooseBackupSide` or a finished `AccountChange` | `dialog = null`; nothing written |

A successful copy also calls `showBackup(info)`, so the card shows the backup now in the cloud.

The manual `BackUp`, `Restore`, `ConfirmRestore` and `ConfirmEmptyBackup` events are unchanged.

## 5. UI (`AccountBackupDialogs.kt`)

- **`ChooseBackupSide`**: the `CustomAlertDialog` content-slot overload.
  - **Content**: the message, then two `BackupChoiceOption`s (new, `components/BackupChoiceOption.kt`). Align to cloud
    comes first. Each option is a selectable row with a radio-style indicator, its name, a one-line description and
    its consequence. The consequence of Overwrite cloud uses `MaterialTheme.colorScheme.error`.
  - **Buttons**: confirm is labelled with the selected option's action, dismiss is "Decide later". `onDismiss` handles
    back and a tap outside too.
  - **Rules**: spacing from `MaterialTheme.spacing`, and the selectable row's role is announced as a radio button for
    accessibility.
- **`AccountChange`**:
  - **Title** by operation: `SIGN_IN` "Signing in", `RESTORE` "Restoring your backup", `BACK_UP` "Backing up",
    `SIGN_OUT` and `DELETE_ACCOUNT` as today.
  - **Buttons** once finished: with `canRetry`, confirm is `CoreUiRes.string.retry` and dismiss is "Close"; otherwise
    "Got it", as today.

Previews: the choice dialog with each option selected, restoring, backing up, the restored result and a retryable
failure.

## 6. Strings (`feature/settings/.../composeResources/values/strings.xml`)

Final wording is settled in the implementation commit; the keys and their content are:

| Key | Content |
|---|---|
| `account_backup_choice_title` | "This account already has a backup" |
| `account_backup_choice_message` | Both sides hold data; only one can be kept; nothing is combined |
| `account_backup_choice_align` | "Align to cloud" |
| `account_backup_choice_align_description` | Put your backup on this device |
| `account_backup_choice_align_consequence` | "Deletes from this device: %1$s, %2$s and %3$s." (games, lists, platforms plurals) |
| `account_backup_choice_overwrite` | "Overwrite cloud" |
| `account_backup_choice_overwrite_description` | Save this device's data as your backup |
| `account_backup_choice_overwrite_consequence` | "Deletes from your account: the backup of %1$s and %2$s made on %3$s." |
| `account_backup_choice_later` | "Decide later" |
| `account_backup_summary_platforms` (plurals) | "%1$d owned platform" / "%1$d owned platforms" |
| `account_backup_restoring_title` | "Restoring your backup" |
| `account_backup_backing_up_title` | "Backing up" |
| `account_backup_signed_in_restored_message` | "You are signed in, and your backup is back on this device: %1$s in %2$s." |
| `account_backup_aligned_message` | "Your backup is now on this device: %1$s in %2$s." |
| `account_backup_overwritten_message` | "This device's data is now your backup: %1$s in %2$s." |
| `account_backup_check_failed_message` | "You are signed in, but your backup couldn't be checked. %1$s" |
| `account_backup_restore_failed_message` | "Your backup couldn't be restored. Nothing on this device was changed. %1$s" |
| `account_backup_back_up_failed_message` | "This device couldn't be backed up. Your backup in the cloud wasn't changed. %1$s" |
| `account_backup_close` | "Close" |

`%1$s` in the failure messages is `RepositoryError.toUiText()`. Games and lists reuse the existing
`account_backup_summary_games` and `account_backup_summary_lists` plurals.

## 7. Unchanged on purpose

- **Welcome flow**: `OnboardingViewModel` and its sign-in page (spec 023).
- **Existing use cases**: `RestoreBackupUseCase`, `BackUpUseCase`, `GetBackupInfoUseCase` and
  `HasLocalUserDataUseCase`, with the manual actions that use them.
- **Storage**: `UserDataDao`, `BackupSyncDao`, the Room schema, the backup format and the Firestore rules.
- **Availability**: `AutoBackupAvailability` and the Gradle flag. The follow-up runs whether automatic backup is
  available or switched on.
