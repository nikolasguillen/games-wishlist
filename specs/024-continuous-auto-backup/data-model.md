# Data Model: Continuous Automatic Backup

No Room entity changes and no schema regeneration. The database stays at `version = 1`. Everything new is either a
plain Kotlin type, a DataStore key, or a read-only DAO method, **except** two new Room entities for the device-side
backup record and pairing (below). Under `core/database/CLAUDE.md` that is an entity change: the database stays at
`version = 1` with its destructive fallback, and the regenerated exported schema is committed with it.

## Domain types (`:core:model`, no Android or Compose)

### `AutoBackupState` (new, `data class`)

What Settings shows, as emitted by `AutoBackupController.state`.

| Field | Type | Meaning |
|---|---|---|
| `available` | `Boolean` | Availability flag (FR-022). When it is `false`, Settings shows neither the switch nor the status. |
| `enabled` | `Boolean` | The user's switch (FR-016). |
| `consentAccepted` | `Boolean` | Whether the one-time confirmation was ever accepted on this device (FR-023). |
| `status` | `AutoBackupStatus` | See below. |
| `lastBackup` | `BackupInfo?` | The last backup this device made or restored for the signed-in account (from `BackupSyncRecordEntity`). `null` for another account or none. |

### `AutoBackupStatus` (new, `sealed interface`, implementations in the same file)

| Case | When |
|---|---|
| `Inactive` | Unavailable, switch off, or signed out |
| `Checking` | Active, first local check not finished yet (R15) |
| `UpToDate` | The fingerprint equals the record for this account |
| `Pending` | A change is waiting for the 5-second window (or the 60-second ceiling) |
| `Saving` | `backUpAutomatically()` is running |
| `WaitingForConnection` | The last attempt failed with `NoNetwork` or `RequestTimeout` |
| `Paused(reason: AutoBackupPauseReason)` | The automatic backup refused to write, by design |
| `Failed(error: RepositoryError)` | Any other failure. `NotSignedIn` means the session expired. |

### `AutoBackupPauseReason` (new, `enum`)

- `ACCOUNT_HAS_OTHER_BACKUP`: the account has a backup and this device is not paired with it (FR-008).
- `NOTHING_TO_BACK_UP`: the device holds nothing a backup covers (FR-009).

### `AutoBackupOutcome` (new, `sealed interface`, the success value of `backUpAutomatically()`)

- `BackedUp(info: BackupInfo)`
- `AlreadyUpToDate`
- `NothingToBackUp`
- `NotPaired`

Failures travel as `AppResult.Failure(RepositoryError)`, as everywhere else. No new `RepositoryError` case is needed.

### `BackupInfo` (unchanged)

`(createdAt: Instant, listCount: Int, gameCount: Int)`. It is now also produced from the device-side record.

## Device preferences (DataStore `settings`, `:core:data`)

### `AutoBackupPreference`, through `AutoBackupPreferenceStore` (domain interface) / `AutoBackupPreferenceStoreImpl`

| Key | Type | Default | Written by |
|---|---|---|---|
| `auto_backup_enabled` | `Boolean` | `false` | `setAutoBackupEnabled(enabled)` |
| `auto_backup_consent_accepted` | `Boolean` | `false` | `setAutoBackupEnabled(true)`, which records consent with the same `edit` |

Both are device-wide. Signing out or changing accounts does not reset them.

## Device-side state (Room, `:core:database`)

Two new entities, registered in `QuestLogDatabase`. The version stays at 1, and `schemas/…/1.json` is regenerated in
the same commit. Neither is user data, so neither is in `UserDataRows` or the backup snapshot.

### `BackupSyncRecordEntity` (`backup_sync_record`)

The last backup this device made, or the last one it restored. There is one row, with fixed primary key `0`,
overwritten each time.

| Column | Type | Notes |
|---|---|---|
| `id` | `Int` | primary key, always `0` |
| `accountId` | `String` | the uid the record belongs to |
| `fingerprint` | `Long` | of the data uploaded or restored (R2) |
| `createdAtEpochMillis` | `Long` | the manifest's time |
| `listCount` | `Int` | from the manifest |
| `gameCount` | `Int` | from the manifest |

### `PairedAccountEntity` (`backup_paired_accounts`)

| Column | Type | Notes |
|---|---|---|
| `accountId` | `String` | primary key |

The transitions are in research R4:
- restore of A → `{A}`
- backup to A → `+A`
- deleting A → `-A`
- sign-out → unchanged

### `BackupSyncDao` (new, `@Dao interface`)

| Member | Notes |
|---|---|
| `observeRecord(): Flow<BackupSyncRecordEntity?>` | |
| `getRecord(): BackupSyncRecordEntity?` | |
| `isPaired(accountId): Boolean` | |
| `recordBackup(record)` | `@Transaction` default body: upsert the record, pair `record.accountId` |
| `recordRestore(record)` | `@Transaction` default body: upsert the record, delete every other paired account, pair `record.accountId` |
| `forgetAccount(accountId)` | `@Transaction` default body: unpair it, delete the record if it is that account's |

- `UserDataDao.replaceUserData(rows, record)` calls `recordRestore` inside its own transaction. `UserDataDao` is the
  one abstract-class DAO and already reaches other DAOs through `database`.
- Written, inside `operationLock`:
  - `backUp()`, manual or automatic, calls `recordBackup` after the manifest commits. The fingerprint comes from the
    rows that were uploaded, and the time and counts from the manifest.
  - `restore()` passes its record to `replaceUserData`, with the fingerprint of the rows being restored.
  - `deleteBackup()` calls `forgetAccount`.

### In memory only

- `deletingAccountIds: Set<String>` in `BackupRepositoryImpl` (R11). An id is added by `deleteBackup()` and removed
  when that account signs out. It is guarded by `operationLock`.

## Fingerprint input (`:core:database`)

### `UserDataFingerprintRows` (new, `data class`, `core/database/.../userdata/`)

| Field | Type | Source columns |
|---|---|---|
| `lists` | `List<ListFingerprintRow>` | `wishlists.id, name, description, icon, coverImagePath` |
| `defaultListId` | `Long` | `default_wishlist.listId` |
| `memberships` | `List<GameListCrossRef>` | `game_list_cross_ref` |
| `ownedPlatformIds` | `List<Int>` | `owned_platforms.platformId` |
| `savedGames` | `List<SavedGameFingerprintRow>` | `games.id, status, priority, notes` for saved games |

- `ListFingerprintRow` and `SavedGameFingerprintRow` are small projection `data class`es, one per file.
- "Saved game" is the same predicate as `UserDataDao.readSavedGames`: a membership, or a non-null status, or a
  non-null priority.
- `UserDataRows.toFingerprintRows()` (`:core:data`, mapper) derives the same structure from a full read. A test proves
  the two paths agree for the same data.

### `UserDataDao` additions (no entity change)

| Member | Returns | Notes |
|---|---|---|
| `observeUserDataInvalidations()` | `Flow<Unit>` | `invalidationTracker.createFlow("wishlists", "default_wishlist", "game_list_cross_ref", "owned_platforms", "games", emitInitialState = false).map { }` |
| `readUserDataFingerprintRows()` | `UserDataFingerprintRows` | `@Transaction`, reads only the columns above |
| `replaceUserData(rows, record)` | `Unit` | **Signature change**: also writes the restore's `BackupSyncRecordEntity` (see `BackupSyncDao.recordRestore`) in the same transaction |

## Fingerprint (`:core:data`, `backup/UserDataFingerprint.kt`)

`internal fun UserDataFingerprintRows.fingerprint(): Long`
- Builds a canonical string: each collection sorted by its id, fields separated by a control character that cannot
  appear in user text (`\u001F`), and records separated by `\u001E`. A `null` is written as a distinct token, never as
  an empty string.
- Hashes the string's UTF-8 bytes with 64-bit FNV-1a.

Validation:
- It is order-insensitive: the same data read in a different order gives the same value.
- Every field is significant: changing any one field changes the value.

## State transitions (`AutoBackupCoordinator`)

| From | Event | To |
|---|---|---|
| any | availability, switch or account becomes false/null | `Inactive`. A waiting window is cancelled. A running attempt is cancelled only on sign-out (R11). |
| `Inactive` | all three become true | `Checking`, then the local check runs |
| any active state | trigger (data invalidation, connection back, becoming active) | local check |
| local check | fingerprint equals the record | `UpToDate`. Any waiting window is dropped. |
| local check | fingerprint differs | `Pending`. The window restarts at 5 s, capped at 60 s since the first `Pending`. |
| `Pending` | window elapses | `Saving` → `backUpAutomatically()` |
| `Saving` | `BackedUp` / `AlreadyUpToDate` | `UpToDate` (and `lastBackup` updates) |
| `Saving` | `NothingToBackUp` / `NotPaired` | `Paused(reason)` |
| `Saving` | `NoNetwork` / `RequestTimeout` | `WaitingForConnection` |
| `Saving` | other failure | `Failed(error)` |
| `WaitingForConnection` | connection back | local check |
| `Failed(NotSignedIn)`, `Failed(BackupTooLarge)` | connection back | ignored (FR-014). Only a data change or the next start retries. |

- A trigger received during `Saving` waits in the conflated channel. After the attempt it starts one new local check,
  so a burst during an upload produces one follow-up attempt at most.
- `Pending` and `Saving` both display as "Saving…" (FR-017's "saving"). `Inactive` and `Checking` display no status
  line.
