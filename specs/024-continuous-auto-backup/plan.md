# Implementation Plan: Continuous Automatic Backup

**Branch**: `024-continuous-auto-backup` | **Date**: 2026-12-07 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/024-continuous-auto-backup/spec.md`

## Summary

A signed-in user who turns on **Automatic backup** in Account & backup gets the same backup as "Back up now", saved
by the app itself:
- 5 seconds after the last change, and at least once a minute during an unbroken run of changes;
- only when it is safe: never over an account's backup from a device that has not been paired with it, and never
  with an empty device;
- with no interruption when offline, and caught up when the connection or the app comes back.

Technically:
- **Change detection is Room's invalidation tracker plus a fingerprint** of the user-owned columns (R1, R2). A pending
  change is "the fingerprint differs from the last backup or restore this device made for this account". It needs no
  flag, survives the app being closed, ignores detail views and release-date refreshes, and ignores restores.
- **The safety rules live in `BackupRepositoryImpl`, under its existing lock** (R5). A new `backUpAutomatically()`
  checks the fingerprint, emptiness and pairing, then runs the same upload as the manual backup.
- **The device now remembers its last backup and its paired accounts** in two new Room tables (R3, R4, owner's
  choice). The manual backup and the restore write them too, and a restore writes its record in the same transaction
  as the data. Settings gets a last-backup time that needs no network.
- **An `AutoBackupCoordinator`** in `:core:data` `commonMain` owns the triggers, the 5 s window, the 60 s ceiling, the
  retry policy and the status (R6, R8). It is started from the three entry points.
- **`NetworkStatusProvider` gains `isOnline: Flow<Boolean>`** on Android, iOS and desktop, so a backup waiting for
  the connection runs as soon as it returns (R7).
- **Availability is one Gradle property, `false` in git**, read through a domain `AutoBackupAvailability` that the
  Pro unlock system will rebind later (R9).
- **Settings gets a switch with a one-time consent dialog and a status line** (R10, R14). The manual actions are
  unchanged.

## Technical Context

**Language/Version**: Kotlin 2.4.20 (JVM toolchain 21, Java 11 bytecode). No Swift change.

**Primary Dependencies**: existing ones only. They are Compose Multiplatform 1.12.1, Koin 4.2.2, Room 2.8.5 (its
`InvalidationTracker.createFlow`), DataStore Preferences 1.2.1, kotlinx-coroutines, and the `buildconfig` plugin 6.1.2
(already in the catalog, newly applied to `:core:data`). No new library.

**Storage**:
- **Room**: two new entities, `BackupSyncRecordEntity` and `PairedAccountEntity`, with `BackupSyncDao`. This is an
  entity change: the version stays at 1 with the destructive fallback, and the regenerated `schemas/…/1.json` is
  committed with it. `UserDataDao` gains one invalidation `Flow` and one light read, and `replaceUserData` takes the
  restore's record.
- **DataStore**: two new keys in the existing `settings` file, for the switch and the consent (data-model.md).
- **Firestore**: unchanged documents and rules. Automatic backups write exactly what manual ones do (FR-023).

**Testing**: JUnit4 + MockK + kotlinx-coroutines-test (virtual time), in `androidHostTest`:
- `:core:data`:
  - `UserDataFingerprintTest` (new)
  - `BackupRepositoryImplTest` (extended)
  - `AutoBackupCoordinatorTest` (new)
  - `AutoBackupPreferenceStoreImplTest` (new)
- `:feature:settings`: `AccountBackupViewModelTest` (extended)
- `:shared`: `KoinGraphTest` and `DesktopKoinGraphTest`

Room cannot run on the host (the existing `:core:database` gap), so `BackupSyncDao`, the invalidation flow, the light
read and the restore transaction are covered by quickstart §3 rows 4, 5, 11, 15 and 17. The repository tests use a
`FakeBackupSyncDao`, an in-memory implementation of the interface, with `UserDataDao` mocked.

**Target Platform**: Android (minSdk 29, compile/targetSdk 37), iOS 16+ and desktop (JVM 17). These are the three
platforms with cloud backup.

**Project Type**: Kotlin Multiplatform app (21 Gradle modules, unchanged)

**Performance Goals**:
- SC-001: in the cloud within 15 s of a change.
- SC-003: within 30 s of being online again.
- SC-007: at most 60 automatic backups for 200 changes.

The local check is one small `@Transaction` read of user columns per trigger burst. It never reads game details.

**Constraints**:
- The previous backup is never left half-replaced (manifest last, unchanged).
- No automatic write over an unpaired account's backup or with an empty device.
- No UI interruption from background work.
- No Firebase type outside `:core:cloud`, and no platform type in a contract.
- `commonMain` has no `android.*`/`java.*`. Every string is a resource.
- Free plan only.

**Scale/Scope**:
- About 25 new Kotlin files (one type per file) and about 20 changed files.
- No new module, route, screen or repository.

No unknowns remain. R1–R15 in [research.md](research.md) resolve every open point, including the 60-second ceiling
the spec left to planning.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-checked after Phase 1 design. Both pass.*

| Principle | Check | Result |
|-----------|-------|--------|
| **I. Module boundaries** | **No new module, no new edge.** `:core:data` already depends on `:core:domain`, `:core:database`, `:core:cloud` and `:core:common`. `:feature:settings` reaches the feature only through two new `:core:domain` use cases. `:androidApp → :core:domain` already exists (`QuestLogApp` already calls `ReleaseRefreshScheduler`). The iOS and desktop `start()` calls sit in `:shared`, which depends on everything. `:core:model` gains four plain types (no Android, no Compose). No navigation change. | ✅ |
| **II. Typed errors** | `backUpAutomatically()` touches the network, so it returns `AppResult<AutoBackupOutcome>`, built with the factories. Errors go through the existing `toRepositoryError()`, and `CancellationException` is rethrown. `hasPendingChanges()` (`Boolean`), `observeLastBackup()` and `observeUserDataInvalidations()` (`Flow`) are local-only and bare, like `hasLocalUserData()`. Error text goes through `RepositoryError.toUiText()` (the `Failed(other)` status). No new `RepositoryError` case. | ✅ |
| **III. UI renders** | `AccountBackupViewModel` decides: whether the switch shows, whether the consent dialog opens, the status `UiText`, and whether to replace the shown last-backup time. `AutoBackupSection` renders `AutoBackupUiModel` and emits `SetAutoBackupEnabled`. The state stays `@Immutable`, `onEvent` stays exhaustive, and collection uses `collectAsStateWithLifecycle()`. | ✅ |
| **IV. Reuse first** | Reused: `CustomAlertDialog` for the consent, `CustomContentCard`, `MaterialTheme.spacing`, `RepositoryError.toUiText()`, `DateUtils.formatDateTime`, the preference-store pattern, the application `CoroutineScope`, `NetworkStatusProvider` (extended rather than duplicated), and `BackupRepository` (extended: **no new repository**). One new component (`AutoBackupSection`): `SettingsRow` is built for edge-to-edge groups (R14). | ✅ |
| **V. Local verification** | `:core:data`, `:feature:settings` and `:shared` host tests; `./gradlew test`; `:androidApp:assembleDebug` with the flag on and off; the iOS link and `xcodebuild` on the Mac. No CI or lint assumed. The iOS and desktop quickstart rows are recorded as not run until run. | ✅ |
| **Persistence** | Two new entities, so the exported schema is regenerated and committed in the same commit. The version stays at `version = 1` with the destructive fallback, and there is no `Migration`. Names follow the module's conventions (`<Name>Entity`, explicit `snake_case` table, a single fixed-key row like `default_wishlist`). **No list-shaped column**: pairing is one row per account. `BackupSyncDao` is an interface with `@Transaction` default bodies. `UserDataDao` stays the only abstract-class DAO. Games are still persisted through `GameDao.saveGame`. | ✅ |
| **Injection** | `dataModule` binds `AutoBackupCoordinator` (as `AutoBackupController`), `AutoBackupPreferenceStoreImpl` and `BuildFlagAutoBackupAvailability`. `:core:database` binds `BackupSyncDao`. `domainModule` binds two `factoryOf` use cases. The ViewModel stays `viewModelOf`, with two more constructor parameters. No `SavedStateHandle`. Both graph tests cover the new bindings. | ✅ |
| **Secrets** | No credential involved. The new generated object holds one boolean. | ✅ |
| **KMP** | All logic is in `commonMain`. The only platform code is `NetworkStatusProvider.isOnline` (three implementations). It is added to `platform-contracts.md` and `desktop-platform-contracts.md` first. No library swap. | ✅ |

**Post-design re-check**: the contracts and data model add nothing beyond the rows above. Applying the `buildconfig`
plugin to `:core:data` is a build-script change using a plugin the project already uses; it is not a new dependency
edge. It is noted under Complexity Tracking for visibility only.

## Project Structure

### Documentation (this feature)

```text
specs/024-continuous-auto-backup/
├── plan.md                         # this file
├── research.md                     # R1–R15
├── data-model.md
├── quickstart.md
├── contracts/auto-backup-contracts.md
├── checklists/requirements.md
└── tasks.md                        # /speckit-tasks, not created here
```

### Source Code (repository root)

```text
gradle.properties                                   + questlog.autoBackupAvailable=false

core/model/src/commonMain/.../core/model/           + AutoBackupState.kt, AutoBackupStatus.kt (sealed, cases in file),
                                                      AutoBackupPauseReason.kt, AutoBackupOutcome.kt (sealed)

core/common/src/commonMain/.../NetworkStatusProvider.kt          + isOnline: Flow<Boolean>
core/common/src/androidMain/.../NetworkStatusProviderImpl.kt     + default-network callbackFlow
core/common/src/iosMain/.../NetworkStatusProviderImpl.kt         + MutableStateFlow from the existing path monitor
core/common/src/desktopMain/.../NetworkStatusProviderImpl.kt     + 15 s interface poll

core/database/
  schemas/<database FQN>/1.json                   regenerated, committed with the entities
  CLAUDE.md                                       UserDataDao note: replaceUserData also writes the restore's record;
                                                  the two new entities in the naming list
  src/commonMain/.../core/database/
    entity/  + BackupSyncRecordEntity.kt, PairedAccountEntity.kt
    dao/     + BackupSyncDao.kt
             UserDataDao.kt                       + observeUserDataInvalidations(), readUserDataFingerprintRows();
                                                    replaceUserData(rows, record)
    userdata/  + UserDataFingerprintRows.kt, ListFingerprintRow.kt, SavedGameFingerprintRow.kt
    QuestLogDatabase.kt                           + the two entities, + backupSyncDao()
    di/DatabaseKoin.kt                            + backupSyncDao binding

core/domain/src/commonMain/.../core/domain/
  backup/    + AutoBackupController.kt, AutoBackupAvailability.kt
  settings/  + AutoBackupPreferenceStore.kt
  repository/BackupRepository.kt                  + backUpAutomatically, hasPendingChanges, observeLastBackup,
                                                    observeUserDataInvalidations
  usecase/backup/  + ObserveAutoBackupStateUseCase.kt, SetAutoBackupEnabledUseCase.kt
  di/DomainKoin.kt                                + two factoryOf

core/data/
  build.gradle.kts                                + buildconfig plugin → internal object AutoBackupBuildFlags
  src/commonMain/.../core/data/
    backup/  + AutoBackupCoordinator.kt, UserDataFingerprint.kt, BuildFlagAutoBackupAvailability.kt,
               AutoBackupConstants.kt (QUIET_WINDOW = 5.s, MAX_WAIT = 60.s)
    mapper/BackupMapper.kt                        + UserDataRows.toFingerprintRows()
    repository/BackupRepositoryImpl.kt            + backUpAutomatically and the record/pairing writes in
                                                    backUp/restore/deleteBackup
    settings/AutoBackupPreferenceStoreImpl.kt     new
    di/DataKoin.kt                                + four bindings
  src/androidHostTest/.../core/data/
    backup/  + UserDataFingerprintTest.kt, AutoBackupCoordinatorTest.kt
    settings/AutoBackupPreferenceStoreImplTest.kt
    repository/BackupRepositoryImplTest.kt        extended
    + FakeBackupSyncDao.kt (in-memory), FakeNetworkStatusProvider.kt and FakeBackupRepository.kt where the tests
      need them

feature/settings/src/commonMain/.../feature/settings/
  AccountBackupViewModel.kt                       + auto-backup state, toggle, consent
  AccountBackupScreen.kt                          + AutoBackupSection; explainer choice
  components/AutoBackupSection.kt                 new
  components/AccountBackupDialogs.kt              + ConfirmAutoBackup
  mapper/AccountBackupUiMapper.kt                 + AutoBackupStatus.toUiText(), AutoBackupState.toUiModel()
  model/  AccountBackupUiState.kt (+ autoBackup, autoBackupAvailable), AccountBackupUiEvent.kt
          (+ SetAutoBackupEnabled, ConfirmAutoBackup), AccountBackupDialog.kt (+ ConfirmAutoBackup),
          AutoBackupUiModel.kt (new)
  composeResources/values/strings.xml             + about 12 strings (contracts)
feature/settings/src/androidHostTest/.../AccountBackupViewModelTest.kt   extended

androidApp/src/main/java/.../QuestLogApp.kt       + get<AutoBackupController>().start()
shared/src/iosMain/.../QuestLogIos.kt             + koin.get<AutoBackupController>().start()
shared/src/desktopMain/.../QuestLogDesktop.kt     + koin.get<AutoBackupController>().start()

docs and instructions
  core/data/CLAUDE.md                             Backup: the automatic-backup rules (record, pairing, lock);
                                                  the application scope's "this feature only" note corrected
  specs/010-kmp-migration/contracts/platform-contracts.md   NetworkStatusProvider.isOnline
  specs/020-desktop-app/contracts/desktop-platform-contracts.md   the desktop row
  docs/backlog.md                                 remove "Continuous automatic backup…" once shipped
  docs/tech-debt.md                               the backup-reminder entry: the timestamp now exists
                                                  (the reminder itself stays open)
  specs/016-cloud-backup-restore/                 untouched (history)
```

**Structure Decision**: the existing layered multi-module layout. Everything lands in existing modules at the tiers
the backup already uses: `:core:data` for the logic, `:core:domain` for the contracts, `:feature:settings` for the UI.

## Implementation order

Each step leaves Android building and `./gradlew test` green. The flag stays `false` in git throughout, so no step
exposes a half-built feature.

1. **Model and domain**: the four `:core:model` types, the three domain interfaces, the `BackupRepository` additions
   (with a stub implementation that returns `NothingToBackUp`), the two use cases, and the Koin registrations.
2. **Fingerprint**: `UserDataFingerprintRows` and the DAO members; `UserDataFingerprint.kt` and `toFingerprintRows()`,
   with tests.
3. **Device state**: the two entities and `BackupSyncDao` (with the regenerated schema), `AutoBackupPreferenceStoreImpl`
   with tests. `backUp` and `deleteBackup` write the record and the pairing, and `restore` passes its record to
   `replaceUserData`, with tests. Visible effect: none.
4. **`backUpAutomatically()`**: the R5 sequence, with tests.
5. **Connectivity**: `NetworkStatusProvider.isOnline` on the three platforms, and the contract docs.
6. **Coordinator**: `AutoBackupCoordinator`, its availability binding and the generated flag, the three `start()`
   calls, and the coordinator tests.
7. **Settings UI**: the ViewModel (with tests), `AutoBackupSection`, the consent dialog, the strings and the explainer.
8. **Docs and rules**: `core/data/CLAUDE.md`, the platform contracts, the backlog and tech-debt edits.
9. **Validation**: quickstart §2 and §3 on Android with the flag on, then iOS and desktop.

## Test cases

### `UserDataFingerprintTest`
- The same rows in a different order give the same value.
- Changing each single field changes the value: list name, description, icon, cover path, default list, a membership,
  an owned platform, status, priority, notes.
- `null` versus empty string notes are distinct.
- FNV-1a 64 matches known vectors (`""`, `"a"`, `"foobar"`).
- `UserDataRows.toFingerprintRows()` keeps exactly the saved-game set of the DAO predicate.

### `BackupRepositoryImplTest` (extended; `FakeCloudAuth`, `FakeCloudBackupStore`, mocked `UserDataDao`, `FakeBackupSyncDao`)
- A manual backup writes the record (account, fingerprint of the uploaded rows, manifest time and counts) and pairs
  the account.
- A restore passes `replaceUserData` a record built from the restored rows and the manifest, and the fake DAO ends up
  with the account paired and every other account unpaired.
- Automatic, signed out → `NotSignedIn`, with no store call.
- Automatic, fingerprint equal → `AlreadyUpToDate`, with no store call.
- Automatic, no user data → `NothingToBackUp`, with no write.
- Automatic, unpaired and a manifest exists → `NotPaired`, with no write.
- Automatic, unpaired and no manifest → backs up and pairs.
- Automatic, paired → backs up without reading pairing from the cloud. The manifest is still read first (the offline
  fail-fast).
- Automatic, offline → `NoNetwork`, and the record is unchanged.
- An automatic backup that waited behind a manual backup of the same data → `AlreadyUpToDate`.
- After `deleteBackup()`, automatic → `NotSignedIn`, and the account is unpaired with its record cleared.
- `observeLastBackup()` emits the record only for the signed-in account.

### `AutoBackupCoordinatorTest` (virtual time; fakes for the repository, preferences, availability, network, account)
- Inactive while unavailable, off or signed out: no repository call on invalidations.
- Becoming active with a pending change → `Pending`, then one attempt at +5 s (FR-001a).
- Becoming active with nothing pending → `UpToDate`, with no attempt.
- 20 invalidations 2 s apart → exactly one attempt, 5 s after the last one (SC-002).
- Invalidations every 3 s for 3 min → an attempt at most every 60 s (FR-004).
- An invalidation during `Saving` → exactly one follow-up attempt.
- Outcome → status mapping, for every row of research R8.
- `WaitingForConnection` plus `isOnline` going false→true → a new attempt. `Failed(NotSignedIn)` plus online → no
  attempt.
- Switch off during `Pending` → no attempt. Switch off during `Saving` → the attempt completes.
- Sign-out during `Saving` → the attempt is cancelled and the status is `Inactive`.
- `start()` twice → one collector.

### `AutoBackupPreferenceStoreImplTest`
- The defaults.
- Enabling records consent; disabling keeps it.

### `FakeBackupSyncDao`
- It implements the same three `@Transaction` rules as the real DAO (`recordBackup`, `recordRestore`,
  `forgetAccount`), and `BackupRepositoryImplTest` relies on them. The real DAO's SQL is checked on a device
  (quickstart rows 11 and 15).

### `AccountBackupViewModelTest` (extended)
- Unavailable or signed out → `autoBackup == null`.
- The signed-out explainer follows availability.
- First switch-on → `ConfirmAutoBackup`, and no use case call. Confirm → `setAutoBackupEnabledUseCase(true)`.
  Dismiss → no call.
- Consent already accepted → switch-on calls the use case directly. Switch-off never opens a dialog.
- Every status maps to its `UiText` and `isProblem`. `Failed(NoNetwork)` never appears, because offline is
  `WaitingForConnection`.
- A newer `lastBackup` replaces the shown backup. An older one does not.
- The existing 35 tests still pass with the two extra mocked use cases.

## Decisions for the owner

Settled by the owner on 2026-12-07:

1. **The device-side record and pairing live in Room** (R3), in two new tables. The cost is the entity change:
   existing development installs recreate their database on the next launch.
2. **The flag is a committed Gradle property, `false`** (R9). Turning the feature on for a release is a one-line
   commit; testing uses `-P` or `~/.gradle/gradle.properties`.
3. **The 60-second ceiling** for an unbroken run of changes (R6).
4. **No closed-app background backup in this version** (R12). Android's WorkManager one-shot is the follow-up.

Still open, and not blocking:

5. **Spec wording to correct** (R13): "reorder a list" (lists have no order), and the assumption that the last-backup
   time was already stored on the device. `/speckit-analyze` will raise both.

## Follow-ups (not in this feature)

- An Android WorkManager one-shot (`CONNECTED`) for a change left pending when the process dies.
- The backup reminder dialog (`docs/tech-debt.md`): the timestamp it needed now exists.
- The "Restore the backup automatically on sign-in" backlog item can reuse the pairing (R4) as its "device and
  account brought together".
- When the Pro unlock system exists: rebind `AutoBackupAvailability`.

## Complexity Tracking

No constitution violation. Listed for visibility only:

| Item | Why needed | Simpler alternative rejected because |
|---|---|---|
| `buildconfig` plugin applied to `:core:data` | Generates the one compile-time availability flag (FR-022), as `:core:network` and `:core:cloud` already do for their keys | A hand-written `const val` in source cannot be flipped per build without editing code; `isDebugBuild` ties availability to the build type, which the spec does not ask for |
| `NetworkStatusProvider` gains a member | The connection's return is a retry trigger (FR-012, SC-003) | A timer retry either misses SC-003 or polls Firestore while offline |
| Two new Room entities and `BackupSyncDao` (owner, 2026-12-07) | The device must remember its last backup and its paired accounts for as long as the data they describe exists (R3) | The `settings` DataStore survives a deleted database, and a restore would be two writes with a window between them |
| `UserDataDao.replaceUserData` takes the restore's record | The record and the restored data commit together, so FR-006 holds without an ordering trick | A second write after the transaction leaves a window where the coordinator sees changed data and an old record |
| `BackupRepository` gains four members | The safety checks must share the manual operations' lock (R5) | Doing the checks in the coordinator is check-then-act across the lock |
