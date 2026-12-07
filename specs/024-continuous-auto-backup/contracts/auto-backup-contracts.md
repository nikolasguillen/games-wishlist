# Contract: Automatic Backup

The interfaces this feature adds or changes, between layers and per platform. They are the agreed shape, not
finished code. The platform rows go into `specs/010-kmp-migration/contracts/platform-contracts.md` and
`specs/020-desktop-app/contracts/desktop-platform-contracts.md` in the same commit as the code that introduces them.

## Domain → data (`:core:domain`, implemented in `:core:data`)

### `AutoBackupController` (new, `core/domain/backup/`)

```kotlin
interface AutoBackupController {
    /** Idempotent. Called once from each platform's entry point, after Koin starts. */
    fun start()
    /** Hot: replays the latest state to every new collector. */
    val state: StateFlow<AutoBackupState>
}
```

- **Implementation**: `AutoBackupCoordinator` (`core/data/.../backup/`, `commonMain`), a `single` in `dataModule`,
  running in the application `CoroutineScope`.
- **It never throws to the caller.** It never shows anything: no dialog, no snackbar, no notification (FR-012).
- **Callers of `start()`**:
  - `QuestLogApp.onCreate` (Android)
  - `startQuestLog` (iOS)
  - `startQuestLogDesktop` (desktop)

  Each sits next to the existing `schedulePeriodicRefresh()` call.

### `AutoBackupAvailability` (new, `core/domain/backup/`)

```kotlin
/** The single place that decides whether automatic backup exists in this build (FR-022a). */
interface AutoBackupAvailability {
    fun observeAvailable(): Flow<Boolean>
}
```

- **Today**: `BuildFlagAutoBackupAvailability` = `flowOf(AutoBackupBuildFlags.AVAILABLE)`, generated from the Gradle
  property `questlog.autoBackupAvailable` (research R9).
- **Later**: the Pro unlock system rebinds this interface and changes nothing else.

### `AutoBackupPreferenceStore` (new, `core/domain/settings/`)

```kotlin
interface AutoBackupPreferenceStore {
    fun observeAutoBackupEnabled(): Flow<Boolean>
    fun observeConsentAccepted(): Flow<Boolean>
    /** Turning it on also records the one-time consent, in the same write. */
    suspend fun setAutoBackupEnabled(enabled: Boolean)
}
```

The implementation is `AutoBackupPreferenceStoreImpl(settingsDataStore)`, the same shape as the other three stores.
`:core:domain` never imports `androidx.datastore`.

### `BackupRepository` (changed)

```kotlin
interface BackupRepository {
    // unchanged: getBackupInfo(), backUp(), restore(), hasLocalUserData(), deleteBackup()

    /**
     * Backs up only if it is safe and needed (research R5). The checks run under the same lock as the manual
     * operations. They are: signed in; account not being deleted; fingerprint differs from the record; device not
     * empty; paired, or the account has no backup.
     */
    suspend fun backUpAutomatically(): AppResult<AutoBackupOutcome>

    /** Local, cheap: whether the device's data differs from the last backup or restore for the signed-in account. */
    suspend fun hasPendingChanges(): Boolean

    /** The last backup this device made or restored for the signed-in account; `null` otherwise. DB/DataStore only. */
    fun observeLastBackup(): Flow<BackupInfo?>

    /** Emits whenever a table a backup covers is written. A hint only: check [hasPendingChanges]. */
    fun observeUserDataInvalidations(): Flow<Unit>
}
```

The existing methods gain side effects; their signatures and return values are unchanged.

| Method | Added behaviour |
|---|---|
| `backUp()` | On success, writes the backup record and pairs the account. |
| `restore()` | On success, writes the record from the restored data and pairs the account. Every other account is unpaired. |
| `deleteBackup()` | Marks the account as being deleted, unpairs it, and clears its record. |

### Use cases (new, `core/domain/usecase/backup/`, all `factoryOf`)

| Use case | Signature | Used by |
|---|---|---|
| `ObserveAutoBackupStateUseCase` | `operator fun invoke(): Flow<AutoBackupState>` | `AccountBackupViewModel` |
| `SetAutoBackupEnabledUseCase` | `suspend operator fun invoke(enabled: Boolean)` | `AccountBackupViewModel` |

The coordinator calls the repository directly. It lives in `:core:data`, below the use cases.

## Platform: `NetworkStatusProvider` (`:core:common`, changed)

```kotlin
interface NetworkStatusProvider {
    val isUnmeteredNetworkAvailable: Boolean          // unchanged
    /** Whether the device can reach the internet now; distinct values only; starts with the current value. */
    val isOnline: Flow<Boolean>
}
```

| | Android | iOS | Desktop |
|---|---|---|---|
| `isOnline` | `callbackFlow` over `registerDefaultNetworkCallback`: `INTERNET` ∧ `VALIDATED` capabilities, unregistered on close | The existing `nw_path_monitor` also writes `status == satisfied` to a `MutableStateFlow` | A poll every 15 s: any `NetworkInterface` up, not loopback, with an address |

- No platform type appears in the signature.
- Consumers mock it (`SettingsViewModelTest` already does). The coordinator's tests use a `MutableStateFlow` fake.
- **Capability exception register**: no row. All three platforms implement it. Desktop's polling is a mechanism
  difference, not a missing capability.

## UI: `:feature:settings` (changed)

### `AccountBackupViewModel`

The constructor gains `observeAutoBackupStateUseCase` and `setAutoBackupEnabledUseCase`.

| `AccountBackupUiState` field | Type | Meaning |
|---|---|---|
| `autoBackup` | `AutoBackupUiModel?` | `null` when unavailable or signed out: nothing is drawn (FR-019, FR-022) |
| `autoBackupAvailable` | `Boolean` | Chooses the signed-out explainer string (research R13) |

`AutoBackupUiModel(enabled: Boolean, status: UiText?, isProblem: Boolean)`
- `status` is `null` for `Inactive` and `Checking`.
- `isProblem` is true for `Failed` and `Paused`. It tints the status line with the error colour.

| Event | Handling |
|---|---|
| `SetAutoBackupEnabled(enabled = true)`, consent not accepted | `dialog = ConfirmAutoBackup` |
| `SetAutoBackupEnabled(enabled = true)`, consent accepted | `setAutoBackupEnabledUseCase(true)` |
| `SetAutoBackupEnabled(enabled = false)` | `setAutoBackupEnabledUseCase(false)`, no dialog |
| `ConfirmAutoBackup` | Clear the dialog, then `setAutoBackupEnabledUseCase(true)` |
| `DismissDialog` on `ConfirmAutoBackup` | Clear the dialog; the switch stays off |

When `AutoBackupState.lastBackup` is newer than the shown `BackupStatusUiModel.Available.lastBackup`, `backup` is
replaced by `lastBackup.toUiModel()`. The ViewModel keeps the `Instant` it last displayed to compare.

The manual operations (`runningOperation`, `ConfirmEmptyBackup`, `ConfirmRestore`) are unchanged (FR-018).

### Status text (`AccountBackupUiMapper`, `AutoBackupStatus.toUiText()`)

| Status | String key | English value |
|---|---|---|
| `UpToDate` | `account_backup_auto_status_up_to_date` | Up to date |
| `Pending`, `Saving` | `account_backup_auto_status_saving` | Saving… |
| `WaitingForConnection` | `account_backup_auto_status_offline` | Waiting for a connection |
| `Paused(ACCOUNT_HAS_OTHER_BACKUP)` | `account_backup_auto_status_paused_other_backup` | Paused: this account already has a backup. Restore it, or tap Back up now to replace it. |
| `Paused(NOTHING_TO_BACK_UP)` | `account_backup_auto_status_paused_empty` | Paused: nothing on this device to back up yet |
| `Failed(NotSignedIn)` | `account_backup_auto_status_sign_in_again` | Paused: sign in again to keep backing up |
| `Failed(other)` | `account_backup_auto_status_problem` | Couldn't back up: %1$s (the argument is `error.toUiText()`) |

Other new strings:
- `account_backup_auto_title`: "Automatic backup"
- `account_backup_auto_consent_title`: "Back up automatically?"
- `account_backup_auto_consent_message`: "Your lists, saved games and owned platforms will be saved to your account a
  few seconds after each change, without asking each time. You can turn this off at any time."
- `account_backup_auto_consent_confirm`: "Turn on"
- `account_backup_explainer_auto`: the signed-out explainer when the feature is available

All of them live in `feature/settings/src/commonMain/composeResources/values/strings.xml` (FR-021).
