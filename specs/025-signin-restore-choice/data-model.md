# Data Model: Restore on Sign-in, with a Choice When the Device Has Data

**Feature**: [spec.md](spec.md) | **Research**: [research.md](research.md)

There is no persistence change: no Room entity, no DataStore key, no Firestore document or rule. Every type below
lives in memory.

## `:core:model` (plain Kotlin, no Android or Compose)

### `LocalDataSummary` (new, `LocalDataSummary.kt`)

What the device holds, in the backup's scope.

| Field | Type | Source | Notes |
|---|---|---|---|
| `gameCount` | `Int` | `readUserDataFingerprintRows().savedGames.size` | Same predicate as the backup's `gameCount` |
| `listCount` | `Int` | `…lists.size` | Includes the default wishlist, as the backup's `listCount` does |
| `ownedPlatformCount` | `Int` | `…ownedPlatformIds.size` | Not available for the cloud side |
| `hasUserData` | `Boolean` | `UserDataDao.hasUserData()` | The only "no data" rule (tech-debt limit inherited) |

### `BackupComparison` (new, `BackupComparison.kt`)

The facts read together under the backup lock, right after a sign-in.

| Field | Type | Meaning |
|---|---|---|
| `cloud` | `BackupInfo?` | The account's backup, `null` when it has none |
| `pairedWithAccount` | `Boolean` | `BackupSyncDao.isPaired(uid)` for the signed-in account |
| `local` | `LocalDataSummary` | The device's side |

### `SignInBackupDecision` (new, sealed, cases in `SignInBackupDecision.kt`)

| Case | When (in this order) | Payload |
|---|---|---|
| `NothingToDo` | `cloud == null`, **or** `pairedWithAccount` | none |
| `RestoreWithoutAsking` | otherwise, `!local.hasUserData` | `cloud: BackupInfo` |
| `AskUser` | otherwise | `local: LocalDataSummary`, `cloud: BackupInfo` |

`BackupInfo` (existing) is unchanged: `createdAt`, `listCount`, `gameCount`.

## `:core:domain`

- `BackupRepository.compareWithCloud(): AppResult<BackupComparison>`. New member; touches the network.
- `DecideSignInBackupUseCase`. New; `suspend operator fun invoke(): AppResult<SignInBackupDecision>`. It maps a
  `BackupComparison` to a decision with the table above. A failure is passed through unchanged.

## `:feature:settings` (UI layer)

### `BackupSide` (new enum, `model/BackupSide.kt`)

`ALIGN_TO_CLOUD` (first, and the default selection), `OVERWRITE_CLOUD`.

### `BackupChoiceUiModel` (new, `model/BackupChoiceUiModel.kt`, `@Immutable`)

| Field | Type | Example (resolved) |
|---|---|---|
| `alignConsequence` | `UiText` | "Deletes from this device: 12 games, 3 lists and 2 owned platforms." |
| `overwriteConsequence` | `UiText` | "Deletes from your account: the backup of 40 games and 5 lists made on 3 Dec 2026, 18:20." |

Built by `mapper/AccountBackupUiMapper.kt` from `AskUser(local, cloud)`. The option names and descriptions, the title
and the buttons are fixed strings, resolved in the composable.

### `AccountBackupDialog` (existing sealed interface; two changes)

- **New**: `data class ChooseBackupSide(val choice: BackupChoiceUiModel, val selected: BackupSide =
  BackupSide.ALIGN_TO_CLOUD)`.
- **Changed**: `AccountChange(operation, outcome: UiText? = null, canRetry: Boolean = false)`.
  - `operation` can now also be `RESTORE` or `BACK_UP`, for the follow-up of a sign-in.
  - `canRetry` only means something once `outcome` is set. It is `false` for `NotSignedIn`, because only a new
    sign-in fixes that (research R7).

### `AccountBackupUiEvent` (existing; three new cases)

| Event | Effect |
|---|---|
| `SelectBackupSide(side: BackupSide)` | Updates `ChooseBackupSide.selected`; writes nothing |
| `ConfirmBackupSide` | Closes the choice; runs restore (align) or back-up (overwrite) as a new operation |
| `RetrySignInFollowUp` | Only for an `AccountChange` with `canRetry`; re-runs the step its `operation` names (research R7) |

`DismissDialog` (existing) closes `ChooseBackupSide` ("decide later") and a finished `AccountChange`, and is still
ignored while an `AccountChange` runs.

## State transitions (sign-in from Account & backup)

```text
SignIn tap
  └─ AccountChange(SIGN_IN) running                      [launchOperation(SIGN_IN)]
       ├─ sign-in cancelled ──────────────────────────────► dialog = null
       ├─ sign-in failed ─────────────────────────────────► AccountChange(SIGN_IN, error)
       └─ signed in → DecideSignInBackupUseCase
            ├─ Failure ───────────────────────────────────► AccountChange(SIGN_IN, "couldn't check…", canRetry)
            │                                                  Retry → decide again · Close → paused as today
            ├─ NothingToDo ───────────────────────────────► AccountChange(SIGN_IN, "You are signed in.")
            ├─ RestoreWithoutAsking
            │    └─ AccountChange(RESTORE) running → RestoreBackupUseCase
            │         ├─ Success ─► card = info; AccountChange(RESTORE, "backup is back: N games in M lists")
            │         └─ Failure ─► AccountChange(RESTORE, "couldn't restore… nothing changed", canRetry)
            └─ AskUser ───────────────────────────────────► ChooseBackupSide(choice, ALIGN_TO_CLOUD)
                                                              [operation ends; runningOperation = null]
ChooseBackupSide
  ├─ SelectBackupSide(x) ─────────────────────────────────► ChooseBackupSide(selected = x)
  ├─ DismissDialog ("Decide later", back, outside) ───────► dialog = null; nothing written; still unpaired
  └─ ConfirmBackupSide
       ├─ ALIGN_TO_CLOUD  ─► launchOperation(RESTORE, AccountChange(RESTORE)) → RestoreBackupUseCase
       │                        Success ─► card = info; AccountChange(RESTORE, "backup is back: N games in M lists")
       │                        Failure ─► AccountChange(RESTORE, error, canRetry)
       └─ OVERWRITE_CLOUD ─► launchOperation(BACK_UP, AccountChange(BACK_UP)) → BackUpUseCase
                                Success ─► card = info; AccountChange(BACK_UP, "backed up N games in M lists")
                                Failure ─► AccountChange(BACK_UP, error, canRetry)
```

Both successful copies pair the device with the account through the existing repository code. A restore records
inside `replaceUserData`; a back-up records through `recordBackup`. `AutoBackupCoordinator` then moves the status to
**Up to date** (research R8).

## Validation rules carried from the spec

- Nothing is written on either side before `ConfirmBackupSide` (FR-006, FR-012).
- Only one cloud operation at a time. `launchOperation` ignores a second one, and `operationLock` serialises the
  repository (FR-016, FR-017).
- A failure leaves `account` set (the user stays signed in) and the device's data unchanged (FR-018).
