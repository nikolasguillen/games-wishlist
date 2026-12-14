---

description: "Task list for continuous automatic backup"
---

# Tasks: Continuous Automatic Backup

**Input**: Design documents from `specs/024-continuous-auto-backup/`

**Prerequisites**: plan.md, spec.md, research.md (R1–R15), data-model.md, contracts/auto-backup-contracts.md, quickstart.md

**Tests**: included. The constitution (Principle V) requires a JVM test for new use-case, ViewModel and mapper logic, and
the plan lists them. Room cannot run on the host, so DAO SQL is checked on a device (quickstart rows 4, 5, 11, 15, 17).

**Organization**: grouped by user story. Execution order is **US5 → US1 → US2 → US3 → US4**, not spec order: US5 (the
safety rules) must exist before any automatic write can be allowed. All five stories except US4 are P1.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependency on an incomplete task)
- **[Story]**: US1–US5, from `spec.md`
- All paths are repo-relative. Windows: use `.\gradlew.bat` where a command says `./gradlew`.

## Rules that apply to every task

- **One type per file**, except a `sealed` hierarchy keeps its direct implementations in its own file. Types in
  `:core:model` carry no Android or Compose dependency. UI-layer models end in `UiModel`.
- **`commonMain` never imports `android.*` or `java.*`.** Dates use `kotlinx-datetime`.
- **Every user-visible string is a resource** (`strings.xml`), wrapped as `UiText` in UiState/UiModels. Never hardcode text.
- **Android must build and `./gradlew test` must pass after every task that ends a group.** Never delete or weaken a test.
- **Do not commit.** The owner reviews and approves each commit (`CLAUDE.md`). Each phase checkpoint is a natural commit
  point to propose.
- The availability flag stays `false` in `gradle.properties`. Do not flip it in a commit.

---

## Phase 1: Setup

**Purpose**: the one build-time switch (FR-022, research R9).

- [X] T001 Add the line `questlog.autoBackupAvailable=false` to `gradle.properties`, under a one-line comment saying it is the fixed availability flag for automatic backup (FR-022) and is turned on with `-Pquestlog.autoBackupAvailable=true` or in `~/.gradle/gradle.properties`.
- [X] T002 In `core/data/build.gradle.kts` apply `alias(libs.plugins.buildconfig)` and add a `buildConfig { }` block that generates `internal object AutoBackupBuildFlags` in package `com.nikolasguillen.questlog.core.data.backup` with one field `AVAILABLE: Boolean`, read from the Gradle property `questlog.autoBackupAvailable` (`providers.gradleProperty(...).orNull?.toBoolean() ?: false`). Copy the shape of the `buildConfig` block in `core/network/build.gradle.kts` (`useKotlinOutput { internalVisibility = true }`). Verify with `./gradlew :core:data:compileAndroidMain --console=plain -q`.

---

## Phase 2: Foundational (blocks every story)

**Purpose**: the types, contracts, tables, fingerprint and preference store every story uses. Nothing here changes
behaviour: the feature is still unreachable.

### Model (`:core:model`)

- [X] T003 [P] Create `core/model/src/commonMain/kotlin/com/nikolasguillen/questlog/core/model/AutoBackupPauseReason.kt`: `enum class AutoBackupPauseReason { ACCOUNT_HAS_OTHER_BACKUP, NOTHING_TO_BACK_UP }`.
- [X] T004 [P] Create `core/model/src/commonMain/kotlin/com/nikolasguillen/questlog/core/model/AutoBackupOutcome.kt`: `sealed interface AutoBackupOutcome` with `data class BackedUp(val info: BackupInfo)`, `data object AlreadyUpToDate`, `data object NothingToBackUp`, `data object NotPaired`, all in the same file.
- [X] T005 [P] Create `core/model/src/commonMain/kotlin/com/nikolasguillen/questlog/core/model/AutoBackupStatus.kt`: `sealed interface AutoBackupStatus` with `data object Inactive`, `Checking`, `UpToDate`, `Pending`, `Saving`, `WaitingForConnection`, `data class Paused(val reason: AutoBackupPauseReason)`, `data class Failed(val error: RepositoryError)`, all in the same file.
- [X] T006 Create `core/model/src/commonMain/kotlin/com/nikolasguillen/questlog/core/model/AutoBackupState.kt`: `data class AutoBackupState(val available: Boolean, val enabled: Boolean, val consentAccepted: Boolean, val status: AutoBackupStatus, val lastBackup: BackupInfo?)` (depends on T005). KDoc each field with its meaning from data-model.md.

### Domain contracts (`:core:domain`)

- [X] T007 [P] Create `core/domain/src/commonMain/kotlin/com/nikolasguillen/questlog/core/domain/backup/AutoBackupController.kt`: `interface AutoBackupController { fun start(); val state: StateFlow<AutoBackupState> }`. KDoc: `start()` is idempotent; `state` replays the latest value; it never shows anything to the user (FR-012).
- [X] T008 [P] Create `core/domain/src/commonMain/kotlin/com/nikolasguillen/questlog/core/domain/backup/AutoBackupAvailability.kt`: `interface AutoBackupAvailability { fun observeAvailable(): Flow<Boolean> }`. KDoc: the single place that decides whether the feature exists in this build (FR-022a); the Pro unlock system rebinds it later.
- [X] T009 [P] Create `core/domain/src/commonMain/kotlin/com/nikolasguillen/questlog/core/domain/settings/AutoBackupPreferenceStore.kt`: `interface AutoBackupPreferenceStore { fun observeAutoBackupEnabled(): Flow<Boolean>; fun observeConsentAccepted(): Flow<Boolean>; suspend fun setAutoBackupEnabled(enabled: Boolean) }`. KDoc: turning it on also records the one-time consent in the same write; `:core:domain` never imports `androidx.datastore`.
- [ ] T010 Create `core/domain/src/commonMain/kotlin/com/nikolasguillen/questlog/core/domain/usecase/backup/ObserveAutoBackupStateUseCase.kt` (`class ObserveAutoBackupStateUseCase(private val controller: AutoBackupController) { operator fun invoke(): Flow<AutoBackupState> = controller.state }`) and `SetAutoBackupEnabledUseCase.kt` (`class SetAutoBackupEnabledUseCase(private val store: AutoBackupPreferenceStore) { suspend operator fun invoke(enabled: Boolean) }`), each in its own file; register both with `factoryOf` in `core/domain/src/commonMain/kotlin/com/nikolasguillen/questlog/core/domain/di/DomainKoin.kt` (depends on T007, T009). **Registration is split** so `KoinGraphTest` stays green at every commit: `SetAutoBackupEnabledUseCase` is registered with T025 (which binds `AutoBackupPreferenceStore`) and `ObserveAutoBackupStateUseCase` with T034 (which binds `AutoBackupController`).

### Database (`:core:database`)

Entity change under `core/database/CLAUDE.md`: the version stays `1`, `fallbackToDestructiveMigration(true)` stays, no `Migration`, and the regenerated schema is committed with these tasks. Neither table is user data: they must not appear in `UserDataRows`, in the backup snapshot, or in the tables the invalidation flow watches.

- [X] T011 [P] Create `core/database/src/commonMain/kotlin/com/nikolasguillen/questlog/core/database/entity/BackupSyncRecordEntity.kt`: `@Entity(tableName = "backup_sync_record")` with `@PrimaryKey val id: Int = 0` ("one row, fixed primary key `0`, like `default_wishlist`"), `accountId: String`, `fingerprint: Long`, `createdAtEpochMillis: Long`, `listCount: Int`, `gameCount: Int`. KDoc: the last backup this device made, or the last one it restored.
- [X] T012 [P] Create `core/database/src/commonMain/kotlin/com/nikolasguillen/questlog/core/database/entity/PairedAccountEntity.kt`: `@Entity(tableName = "backup_paired_accounts")` with `@PrimaryKey val accountId: String`. KDoc: one row per account this device has been brought together with (FR-008). No list-shaped column.
- [X] T013 Create `core/database/src/commonMain/kotlin/com/nikolasguillen/questlog/core/database/dao/BackupSyncDao.kt` as a `@Dao interface` (not an abstract class) with: `fun observeRecord(): Flow<BackupSyncRecordEntity?>`, `suspend fun getRecord(): BackupSyncRecordEntity?`, `suspend fun isPaired(accountId: String): Boolean` (`SELECT EXISTS(SELECT 1 FROM backup_paired_accounts WHERE accountId = :accountId)`), protected-style `@Insert(onConflict = REPLACE)` upserts for both entities, queries to delete every other paired account and to delete one paired account / the record, and three `@Transaction` default-body functions: `recordBackup(record)` (upsert the record, pair `record.accountId`), `recordRestore(record)` (upsert the record, delete every paired account except `record.accountId`, pair it) and `forgetAccount(accountId)` (unpair it, delete the record if it is that account's) (depends on T011, T012).
- [X] T014 Register `BackupSyncRecordEntity` and `PairedAccountEntity` in `@Database(entities = [...])` and add `abstract fun backupSyncDao(): BackupSyncDao` in `core/database/src/commonMain/kotlin/com/nikolasguillen/questlog/core/database/QuestLogDatabase.kt`, bind it in `core/database/src/commonMain/kotlin/com/nikolasguillen/questlog/core/database/di/DatabaseKoin.kt` next to `userDataDao()`. Keep `version = 1`. Run `./gradlew :core:database:kspAndroidMain --console=plain -q`, confirm `core/database/schemas/<database FQN>/1.json` now lists both tables and that `schemas/` still holds exactly one directory (depends on T013).
- [X] T015 [P] Create the fingerprint input types in `core/database/src/commonMain/kotlin/com/nikolasguillen/questlog/core/database/userdata/`, one file each: `ListFingerprintRow.kt` (`id: Long, name: String, description: String?, icon: String?, coverImagePath: String?` — match the real nullability and types of `ListEntity`), `SavedGameFingerprintRow.kt` (`id: Int, status, priority, notes` — match `GameEntity`'s column types), `UserDataFingerprintRows.kt` (`lists: List<ListFingerprintRow>`, `defaultListId: Long`, `memberships: List<GameListCrossRef>`, `ownedPlatformIds: List<Int>`, `savedGames: List<SavedGameFingerprintRow>`). Read `ListEntity.kt` and `GameEntity.kt` first for the exact types.

### Fingerprint and device-side logic (`:core:data`)

- [X] T016 [P] Create `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/backup/UserDataFingerprint.kt`: `internal fun UserDataFingerprintRows.fingerprint(): Long`. Build a canonical string with each collection sorted by its id, fields separated by `\u001F` and records by `\u001E`, a `null` written as a distinct token and never as an empty string, then hash its UTF-8 bytes with 64-bit FNV-1a (offset basis `0xcbf29ce484222325`, prime `0x100000001b3`), implemented in plain Kotlin (no new dependency) (depends on T015).
- [X] T017 [P] Create `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/backup/UserDataFingerprintTest.kt` (JUnit4): same rows in a different order give the same value; changing each single field changes the value (list name, description, icon, cover path, default list, a membership, an owned platform, status, priority, notes); `null` and empty-string notes differ; FNV-1a 64 matches the known vectors for `""` (`0xcbf29ce484222325`), `"a"` (`0xaf63dc4c8601ec8c`) and `"foobar"` (`0x85944171f73967e8`). Expose the raw hash through an `internal fun fnv1a64(bytes: ByteArray): Long` in T016's file so the vectors can be tested directly (depends on T016).
- [X] T018 Add `internal fun UserDataRows.toFingerprintRows(): UserDataFingerprintRows` to `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/mapper/BackupMapper.kt`, keeping exactly the saved-game set `UserDataDao.readSavedGames` selects (a membership, or a non-null status, or a non-null priority), and add a case to `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/mapper/BackupMapperTest.kt` proving a game with no membership, status or priority is excluded (depends on T015).
- [ ] T019 Extend `core/database/src/commonMain/kotlin/com/nikolasguillen/questlog/core/database/dao/UserDataDao.kt`: add `fun observeUserDataInvalidations(): Flow<Unit>` built on `database.invalidationTracker.createFlow("wishlists", "default_wishlist", "game_list_cross_ref", "owned_platforms", "games", emitInitialState = false).map { }` (never the two new tables); add `@Transaction open suspend fun readUserDataFingerprintRows(): UserDataFingerprintRows` reading only the columns of `UserDataFingerprintRows`, with the same saved-game predicate as `readSavedGames`; and change `replaceUserData(rows)` to `replaceUserData(rows: UserDataRows, record: BackupSyncRecordEntity)`, which after the existing writes calls `database.backupSyncDao().recordRestore(record)` inside the same `@Transaction`. `replaceUserData` must still not clear the two new tables (depends on T013, T015).
- [ ] T020 Update `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/repository/BackupRepositoryImpl.kt` `restore()` to the new `replaceUserData` signature: build the record as `BackupSyncRecordEntity(accountId = uid, fingerprint = rows.toFingerprintRows().fingerprint(), createdAtEpochMillis = manifest.createdAtEpochMillis, listCount = manifest.listCount, gameCount = manifest.gameCount)` from the rows being restored and the manifest being restored. Update every `replaceUserData` stub in `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/repository/BackupRepositoryImplTest.kt` to the new signature and keep all 26 existing tests green (depends on T016, T018, T019).
- [ ] T021 [P] Create `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/settings/AutoBackupPreferenceStoreImpl.kt` (`internal class AutoBackupPreferenceStoreImpl(private val settingsDataStore: DataStore<Preferences>) : AutoBackupPreferenceStore`) with `booleanPreferencesKey("auto_backup_enabled")` default `false` and `booleanPreferencesKey("auto_backup_consent_accepted")` default `false`; `setAutoBackupEnabled(true)` writes both keys in one `edit`, `setAutoBackupEnabled(false)` writes only the first. Copy the shape of `OnboardingPreferenceStoreImpl.kt` (depends on T009).
- [ ] T022 [P] Create `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/settings/AutoBackupPreferenceStoreImplTest.kt` using `InMemoryPreferencesDataStore` (from `.../scheduler/`): defaults are `false`/`false`; enabling sets both; disabling keeps consent `true` (depends on T021).
- [ ] T023 [P] Create `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/backup/BuildFlagAutoBackupAvailability.kt`: `internal class BuildFlagAutoBackupAvailability : AutoBackupAvailability { override fun observeAvailable() = flowOf(AutoBackupBuildFlags.AVAILABLE) }` (depends on T002, T008).
- [ ] T024 Extend the `BackupRepository` interface in `core/domain/src/commonMain/kotlin/com/nikolasguillen/questlog/core/domain/repository/BackupRepository.kt` with `suspend fun backUpAutomatically(): AppResult<AutoBackupOutcome>`, `suspend fun hasPendingChanges(): Boolean`, `fun observeLastBackup(): Flow<BackupInfo?>`, `fun observeUserDataInvalidations(): Flow<Unit>`, each with the KDoc from contracts/auto-backup-contracts.md. In `BackupRepositoryImpl` add **temporary working stubs** so Android still builds: `backUpAutomatically` returns `AppResult.success(AutoBackupOutcome.NothingToBackUp)`, `hasPendingChanges` returns `false`, `observeLastBackup` returns `flowOf(null)`, `observeUserDataInvalidations` delegates to `userDataDao.observeUserDataInvalidations()`. They are replaced in T028 (depends on T004, T019).
- [ ] T025 Bind in `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/di/DataKoin.kt`: `singleOf(::AutoBackupPreferenceStoreImpl) { bind<AutoBackupPreferenceStore>() }` and `singleOf(::BuildFlagAutoBackupAvailability) { bind<AutoBackupAvailability>() }` (depends on T021, T023). `BackupRepositoryImpl` still binds with `singleOf` and now receives `BackupSyncDao` in T026. Also register `factoryOf(::SetAutoBackupEnabledUseCase)` in `DomainKoin.kt` (T010).

**Checkpoint**: `./gradlew :core:database:kspAndroidMain :core:data:testAndroidHostTest :shared:testAndroidHostTest --console=plain -q` passes. `./gradlew :androidApp:assembleDebug` passes. The app behaves exactly as before. Good point to propose a commit to the owner (include `core/database/schemas/`).

---

## Phase 3: User Story 5 — A new device never wipes the backup I already have (P1) 🎯 safety gate

**Goal**: `backUpAutomatically()` and the device's backup record and pairing, with every rule that protects the cloud
copy (FR-007 to FR-011, research R4, R5, R11), exercised at repository level.

**Independent Test**: `BackupRepositoryImplTest` shows an unpaired device never replaces an existing backup, an empty
device never replaces any backup, and a manual backup, a restore or an empty cloud pairs the device. Quickstart rows 10–16 on a device.

### Tests for User Story 5 (write first, expect them to fail)

- [ ] T026 [P] [US5] Create `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/local/FakeBackupSyncDao.kt`: an in-memory `BackupSyncDao` (a `MutableStateFlow` record and a `MutableSet` of paired ids) that implements `recordBackup`, `recordRestore` and `forgetAccount` with exactly the semantics in T013, plus a `recordedBackups` call log for assertions.
- [ ] T027 [US5] In `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/repository/BackupRepositoryImplTest.kt` add the constructor argument `FakeBackupSyncDao()` and these tests (names as sentences, like the existing ones): manual backup writes the record (account, fingerprint of the uploaded rows, manifest time and counts) and pairs the account; restore passes `replaceUserData` a record built from the restored rows and manifest, and the fake DAO ends with the account paired and every other account unpaired; automatic signed out → `NotSignedIn` with no store call; automatic with fingerprint equal to the record → `AlreadyUpToDate` with no store call; automatic with `hasUserData() == false` → `NothingToBackUp` with no write; automatic unpaired and a manifest exists → `NotPaired` with no write; automatic unpaired and no manifest → backs up and pairs; automatic paired → backs up; automatic offline → `NoNetwork` and the record unchanged; an automatic backup that waited behind a manual backup of the same data → `AlreadyUpToDate`; after `deleteBackup()` an automatic backup → `NotSignedIn`, the account is unpaired and its record cleared; `observeLastBackup()` emits the record only for the signed-in account and `null` for another; sign-out leaves the pairing in place (US5 §6) (depends on T024, T026).

### Implementation for User Story 5

- [ ] T028 [US5] Implement in `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/repository/BackupRepositoryImpl.kt` (add `BackupSyncDao` to the constructor; `singleOf` in `DataKoin.kt` resolves it from `databaseModule`): extract the body of `backUp()` into a private routine that is shared with the new automatic path and, after `writeManifest`, calls `backupSyncDao.recordBackup(...)` with the fingerprint of the **rows that were uploaded** (`rows.toFingerprintRows().fingerprint()`), the manifest time and counts; implement `backUpAutomatically()` inside `operationLock` in exactly the order of research R5 (signed out → `NotSignedIn`; account in the in-memory `deletingAccountIds` set → `NotSignedIn`; light `readUserDataFingerprintRows().fingerprint()` equal to the record for this account → `AlreadyUpToDate`; `hasUserData()` false → `NothingToBackUp`; not paired → read the manifest, exists → `NotPaired`, none → continue; then the shared routine → `BackedUp(info)`); implement `hasPendingChanges()` (record missing or for another account or fingerprint differs), `observeLastBackup()` (`backupSyncDao.observeRecord()` combined with the current account id, mapped to `BackupInfo`, `null` when the record is for another account) and keep `observeUserDataInvalidations()`; make `deleteBackup()` add the uid to `deletingAccountIds` before it deletes and call `backupSyncDao.forgetAccount(uid)`; remove the uid from `deletingAccountIds` when that account signs out (observe `cloudAuth.currentUser` in a small helper, or clear it on the next `currentUid()` returning `null`). `CancellationException` is rethrown first and every other throwable goes through `toRepositoryError()` (depends on T027).
- [ ] T029 [US5] Run `./gradlew :core:data:testAndroidHostTest --console=plain -q`; all T027 tests and the 26 existing ones pass. Then `./gradlew :shared:testAndroidHostTest --console=plain -q` (`KoinGraphTest` proves `BackupSyncDao` resolves).

**Checkpoint**: the repository can back up safely and no UI or coordinator uses it yet. Propose a commit.

---

## Phase 4: User Story 1 — My changes reach the cloud without my doing anything (P1) 🎯 MVP

**Goal**: with the flag, the switch and an account, a change produces a backup with no action from the user, and the
status is observable (FR-001, FR-001a, FR-002, FR-006, FR-011).

**Independent Test**: `AutoBackupCoordinatorTest` (basic cases) plus quickstart rows 3, 4, 5, 17: add a game, see a new manifest within 15 s; search or change the theme and see none; restore and see none.

### Tests for User Story 1

- [ ] T030 [P] [US1] Create `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/backup/FakeBackupRepository.kt`: a hand-written `BackupRepository` fake with `MutableSharedFlow<Unit>` for invalidations, `MutableStateFlow<BackupInfo?>` for the last backup, a settable `pending: Boolean`, a queue of results for `backUpAutomatically()`, and an `automaticCalls` counter. Unused methods throw `NotImplementedError`.
- [ ] T031 [US1] Create `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/backup/AutoBackupCoordinatorTest.kt` (JUnit4, `StandardTestDispatcher`, `runTest` virtual time; fakes: `FakeBackupRepository`, a `MutableStateFlow<Boolean>` availability, an in-memory `AutoBackupPreferenceStore` fake, a `MutableStateFlow<Account?>` behind a fake `AccountRepository`). Cases for this story: inactive while unavailable, off or signed out (no repository call on invalidations); becoming active with a pending change → `Pending` then one attempt at +5 s (FR-001a); becoming active with nothing pending → `UpToDate` with no attempt; an invalidation with an unchanged fingerprint (`pending == false`) → no attempt (FR-002, FR-006); every outcome → status row of research R8 except the offline and sign-in-again retry rules (those are US3); `start()` called twice → one collector; the status carries `lastBackup` from `observeLastBackup()` (depends on T030).

### Implementation for User Story 1

- [ ] T032 [P] [US1] Create `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/backup/AutoBackupConstants.kt`: `internal val AUTO_BACKUP_QUIET_WINDOW = 5.seconds` and `internal val AUTO_BACKUP_MAX_WAIT = 60.seconds` with KDoc citing FR-003 and FR-004.
- [ ] T033 [US1] Create `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/backup/AutoBackupCoordinator.kt` implementing `AutoBackupController`: constructor `(backupRepository: BackupRepository, accountRepository: AccountRepository, preferenceStore: AutoBackupPreferenceStore, availability: AutoBackupAvailability, scope: CoroutineScope)`; `state` is a `MutableStateFlow(AutoBackupState(available = false, enabled = false, consentAccepted = false, status = Inactive, lastBackup = null))` exposed read-only; `start()` is guarded by `Mutex.tryLock` like `ReleaseReminderCoordinator` and launches one collector in `scope`. The collector follows `combine(availability, enabled, account)` with `collectLatest`: when any of the three is false/null the status is `Inactive`; otherwise `Checking`, then a **local check** (`hasPendingChanges()`: false → `UpToDate`; true → `Pending`), then a fixed `delay(AUTO_BACKUP_QUIET_WINDOW)` restarted by each invalidation (the 60 s ceiling and the serialised follow-up come in US2), then `Saving` → `backUpAutomatically()` → the status of research R8's outcome table (`BackedUp`/`AlreadyUpToDate` → `UpToDate`, `NothingToBackUp` → `Paused(NOTHING_TO_BACK_UP)`, `NotPaired` → `Paused(ACCOUNT_HAS_OTHER_BACKUP)`, `Failure(NoNetwork|RequestTimeout)` → `WaitingForConnection`, any other failure → `Failed(error)`). The whole state also mirrors `consentAccepted`, `enabled`, `available` and `observeLastBackup()`. The coordinator must never throw: rethrow `CancellationException`, map everything else (depends on T028, T031, T032).
- [ ] T034 [US1] Bind it in `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data/di/DataKoin.kt`: `singleOf(::AutoBackupCoordinator) { bind<AutoBackupController>() }`. The constructor's `CoroutineScope` resolves to the existing application scope (depends on T033). Also register `factoryOf(::ObserveAutoBackupStateUseCase)` in `DomainKoin.kt` (T010).
- [ ] T035 [P] [US1] Call `koin.get<AutoBackupController>().start()` right after `schedulePeriodicRefresh()` in `shared/src/iosMain/kotlin/com/nikolasguillen/questlog/shared/QuestLogIos.kt` (inside `startQuestLog`) (depends on T034).
- [ ] T036 [P] [US1] In `shared/src/desktopMain/kotlin/com/nikolasguillen/questlog/shared/QuestLogDesktop.kt`, inside `startQuestLogDesktop`, call `koin.get<AutoBackupController>().start()` right after `schedulePeriodicRefresh()` (depends on T034).
- [ ] T037 [P] [US1] In `androidApp/src/main/java/com/nikolasguillen/questlog/QuestLogApp.kt` inject `AutoBackupController` the same way `ReleaseRefreshScheduler` is injected, and call `start()` right after `releaseRefreshScheduler.schedulePeriodicRefresh()` (depends on T034).
- [ ] T038 [US1] Run `./gradlew :core:data:testAndroidHostTest :shared:testAndroidHostTest :androidApp:assembleDebug --console=plain -q`, and `.\gradlew.bat :shared:desktopTest --console=plain -q` for `DesktopKoinGraphTest`. Confirm the T031 cases pass.

**Checkpoint**: with `-Pquestlog.autoBackupAvailable=true` and a switch value set in DataStore (there is no UI yet, so use a debug-only shortcut or test only through unit tests), a change produces a backup. Still `false` in git. MVP of the engine. Propose a commit.

---

## Phase 5: User Story 2 — Bursts of changes become a single backup (P1)

**Goal**: one backup per burst, a bounded wait for an unbroken run, one follow-up for a change made during an upload,
and cancellation rules (FR-003, FR-004, FR-005, FR-020, SC-002, SC-007).

**Independent Test**: coordinator tests with virtual time; quickstart rows 6, 7, 18, 19.

### Tests for User Story 2

- [ ] T039 [US2] Add to `AutoBackupCoordinatorTest.kt`: 20 invalidations 2 s apart → exactly one `backUpAutomatically()` call, 5 s after the last (SC-002); invalidations every 3 s for 3 min → an attempt at most every 60 s and at least one at ≈60 s (FR-004); an invalidation during `Saving` → exactly one follow-up attempt after it, never two attempts at once (FR-005); switch turned off during `Pending` → no attempt; switch turned off during `Saving` → that attempt completes and no further one starts (FR-020); sign-out during `Saving` → the attempt is cancelled and the status is `Inactive` (research R11) (depends on T031).

### Implementation for User Story 2

- [ ] T040 [US2] In `AutoBackupCoordinator.kt` replace the fixed delay with a quiet-window-plus-ceiling timer: the window restarts on every trigger and fires 5 s after the last, but never later than `AUTO_BACKUP_MAX_WAIT` after the **first** trigger that found a pending change. Run attempts in a single loop so only one runs at a time; triggers that arrive during an attempt wait in a `Channel.CONFLATED` and start one new local check afterwards. Launch the attempt in the coordinator's `scope` (not in the `collectLatest` branch) so turning the switch off or the flag off cancels only a waiting window, while a signed-out account (the account flow going `null`) cancels the running attempt too. Keep `start()` idempotent (depends on T039).
- [ ] T041 [US2] Run `./gradlew :core:data:testAndroidHostTest --console=plain -q`; all T039 cases pass.

**Checkpoint**: grouping and bounds hold. Propose a commit.

---

## Phase 6: User Story 3 — It stays out of the way when it cannot work (P1)

**Goal**: offline and failure behaviour with no interruption: retry when the connection returns, never in a loop,
pending changes survive the app closing (FR-012 to FR-015, SC-003, SC-005).

**Independent Test**: coordinator tests with a fake `NetworkStatusProvider`; quickstart rows 8, 9, 21, 22.

### Connectivity (`NetworkStatusProvider.isOnline`, research R7)

- [ ] T042 [P] [US3] Add `val isOnline: Flow<Boolean>` (KDoc: whether the device can reach the internet now; distinct values only; starts with the current value) to `core/common/src/commonMain/kotlin/com/nikolasguillen/questlog/core/common/NetworkStatusProvider.kt`.
- [ ] T043 [P] [US3] Implement it in `core/common/src/androidMain/kotlin/com/nikolasguillen/questlog/core/common/NetworkStatusProviderImpl.kt` with `callbackFlow` over `ConnectivityManager.registerDefaultNetworkCallback`: `true` when the default network has `NET_CAPABILITY_INTERNET` and `NET_CAPABILITY_VALIDATED`, unregister in `awaitClose`, `distinctUntilChanged()`. `ACCESS_NETWORK_STATE` is already declared in `androidApp/src/main/AndroidManifest.xml` (depends on T042).
- [ ] T044 [P] [US3] Implement it in `core/common/src/iosMain/kotlin/com/nikolasguillen/questlog/core/common/NetworkStatusProviderImpl.kt`: the existing `nw_path_monitor` handler also writes `status == satisfied` into a `MutableStateFlow<Boolean>(false)`; expose it with `distinctUntilChanged()` (depends on T042). Not buildable on Windows: say so in the report.
- [ ] T045 [P] [US3] Implement it in `core/common/src/desktopMain/kotlin/com/nikolasguillen/questlog/core/common/NetworkStatusProviderImpl.kt`: a `flow` that every 15 s checks whether `NetworkInterface.getNetworkInterfaces()` has an interface that is up, not loopback and has an address, with `distinctUntilChanged()` (depends on T042).
- [ ] T046 [P] [US3] Update any existing implementer or mock of `NetworkStatusProvider` that stops compiling (search `NetworkStatusProvider` under `**/src/*Test/**`; `feature/settings/src/androidHostTest/kotlin/com/nikolasguillen/questlog/feature/settings/SettingsViewModelTest.kt` mocks it, which keeps working). Then run `./gradlew :core:common:compileAndroidMain :feature:settings:testAndroidHostTest --console=plain -q` (depends on T042).

### Tests for User Story 3

- [ ] T047 [P] [US3] Create `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data/backup/FakeNetworkStatusProvider.kt` (`isOnline` backed by a `MutableStateFlow<Boolean>`, `isUnmeteredNetworkAvailable` settable) (depends on T042).
- [ ] T048 [US3] Add to `AutoBackupCoordinatorTest.kt`: `WaitingForConnection` plus `isOnline` going false→true → a new attempt within the quiet window (SC-003); `Failed(NotSignedIn)` plus online → no attempt (FR-014); `Failed(BackupTooLarge)` plus online → no attempt; `Failed(other)` plus online → one attempt; after `Failed(NotSignedIn)` the next invalidation does attempt again (FR-014: "retried only on the next change or opening of the app"); no timer-driven retry exists (advance 10 minutes of virtual time with no event → no attempt); a pending change left from before `start()` is found by the first local check and backed up (FR-013) (depends on T031, T047).

### Implementation for User Story 3

- [ ] T049 [US3] Add `networkStatusProvider: NetworkStatusProvider` to `AutoBackupCoordinator`'s constructor. Treat a `false → true` transition of `isOnline` as a trigger (a new local check) only while the status is `WaitingForConnection` or `Failed(error)` where `error` is neither `NotSignedIn` nor `BackupTooLarge`; ignore it in every other state. Keep the rule table of research R8 in a single `when` in the coordinator, with a KDoc line per row (depends on T040, T042, T048).
- [ ] T050 [US3] Run `./gradlew :core:data:testAndroidHostTest :shared:testAndroidHostTest :androidApp:assembleDebug --console=plain -q` and `.\gradlew.bat :shared:desktopTest --console=plain -q`.

**Checkpoint**: offline and failure handling complete. Propose a commit.

---

## Phase 7: User Story 4 — I can see whether it is working, and turn it off (P2)

**Goal**: the switch, the consent dialog, the status line and the last-backup time in Account & backup, with the manual
actions unchanged (FR-016 to FR-019, FR-021, FR-023, clarifications of 2026-12-07).

**Independent Test**: `AccountBackupViewModelTest`; quickstart rows 1, 2, 3, 19.

### Strings and model

- [ ] T051 [P] [US4] Add to `feature/settings/src/commonMain/composeResources/values/strings.xml` exactly these keys and English values (contracts/auto-backup-contracts.md): `account_backup_auto_title` "Automatic backup"; `account_backup_auto_status_up_to_date` "Up to date"; `account_backup_auto_status_saving` "Saving…"; `account_backup_auto_status_offline` "Waiting for a connection"; `account_backup_auto_status_paused_other_backup` "Paused: this account already has a backup. Restore it, or tap Back up now to replace it."; `account_backup_auto_status_paused_empty` "Paused: nothing on this device to back up yet"; `account_backup_auto_status_sign_in_again` "Paused: sign in again to keep backing up"; `account_backup_auto_status_problem` "Couldn't back up: %1$s"; `account_backup_auto_consent_title` "Back up automatically?"; `account_backup_auto_consent_message` "Your lists, saved games and owned platforms will be saved to your account a few seconds after each change, without asking each time. You can turn this off at any time."; `account_backup_auto_consent_confirm` "Turn on"; `account_backup_explainer_auto` the signed-out explainer for when the feature is available (do not say "Nothing is backed up unless you tap Back up now").
- [ ] T052 [P] [US4] Create `feature/settings/src/commonMain/kotlin/com/nikolasguillen/questlog/feature/settings/model/AutoBackupUiModel.kt`: `@Immutable data class AutoBackupUiModel(val enabled: Boolean, val status: UiText?, val isProblem: Boolean)`. KDoc: `status` is `null` for `Inactive` and `Checking`; `isProblem` is true for `Failed` and `Paused`.
- [ ] T053 [US4] Extend `.../feature/settings/model/AccountBackupUiState.kt` with `val autoBackup: AutoBackupUiModel? = null` (null when unavailable or signed out: nothing is drawn, FR-019/FR-022) and `val autoBackupAvailable: Boolean = false`; `.../model/AccountBackupUiEvent.kt` with `data class SetAutoBackupEnabled(val enabled: Boolean)` and `data object ConfirmAutoBackup`; `.../model/AccountBackupDialog.kt` with `data object ConfirmAutoBackup` (depends on T052).
- [ ] T054 [US4] In `.../feature/settings/mapper/AccountBackupUiMapper.kt` add `internal fun AutoBackupStatus.toUiText(): UiText?` using the key table of contracts/auto-backup-contracts.md (`Pending` and `Saving` both → `account_backup_auto_status_saving`; `Failed(NotSignedIn)` → sign-in-again; `Failed(other)` → `account_backup_auto_status_problem` with `error.toUiText()` from `:core:ui` as the argument; `Inactive`/`Checking` → `null`) and `internal fun AutoBackupState.toUiModel(): AutoBackupUiModel?` (null when `!available`) (depends on T051, T052).

### Tests for User Story 4 (write first)

- [ ] T055 [US4] In `feature/settings/src/androidHostTest/kotlin/com/nikolasguillen/questlog/feature/settings/AccountBackupViewModelTest.kt` add two mocked use cases (`ObserveAutoBackupStateUseCase`, `SetAutoBackupEnabledUseCase`) with defaults `every { observeAutoBackupStateUseCase() } returns flowOf(...)` to `viewModel()` and keep all 35 existing tests passing; add cases: unavailable or signed out → `autoBackup == null`; the signed-out explainer follows availability; first switch-on → `dialog == ConfirmAutoBackup` and no `setAutoBackupEnabledUseCase` call; `ConfirmAutoBackup` → dialog cleared and `setAutoBackupEnabledUseCase(true)` called; `DismissDialog` on it → no call; consent already accepted → switch-on calls the use case directly; switch-off never opens a dialog and calls the use case with `false`; every `AutoBackupStatus` maps to its text and `isProblem`; a newer `lastBackup` replaces the shown `BackupStatusUiModel.Available` and an older one does not; manual back up and restore behave as before with the switch on (FR-018) (depends on T053, T054).

### Implementation for User Story 4

- [ ] T056 [US4] In `.../feature/settings/AccountBackupViewModel.kt` add the constructor parameters `observeAutoBackupStateUseCase: ObserveAutoBackupStateUseCase` and `setAutoBackupEnabledUseCase: SetAutoBackupEnabledUseCase` (the registration in `shared/src/commonMain/kotlin/com/nikolasguillen/questlog/shared/di/ViewModelModule.kt` is `viewModelOf(::AccountBackupViewModel)` and needs no change); collect `observeAutoBackupStateUseCase()` for the ViewModel's life and map it to `autoBackup`, `autoBackupAvailable`, and the last-backup replacement (keep the `Instant` last shown and replace `backup` with `lastBackup.toUiModel()` only when strictly newer); handle `SetAutoBackupEnabled` and `ConfirmAutoBackup` exactly as the table in contracts/auto-backup-contracts.md; leave `launchOperation`, `ConfirmEmptyBackup` and `ConfirmRestore` untouched (depends on T055).
- [ ] T057 [P] [US4] Create `.../feature/settings/components/AutoBackupSection.kt`: `internal fun AutoBackupSection(model: AutoBackupUiModel, onEnabledChange: (Boolean) -> Unit, modifier: Modifier = Modifier)`, a `CustomContentCard` (from `:core:ui`) with the title (`account_backup_auto_title`), the status `Text` when `status != null` (error colour from `MaterialTheme.colorScheme.error` when `isProblem`), and a Material `Switch(checked = model.enabled, onCheckedChange = onEnabledChange)` in a Row. Use `MaterialTheme.spacing` tokens, no `dp` literals; check `core/ui/src/commonMain/kotlin/com/nikolasguillen/questlog/core/ui/component/` for an existing helper first (depends on T052).
- [ ] T058 [US4] In `.../feature/settings/components/AccountBackupDialogs.kt` add the `AccountBackupDialog.ConfirmAutoBackup` branch with `CustomAlertDialog` (title/message/confirm from T051, dismiss `CoreUiRes.string.cancel`), the same shape as `ConfirmRestore`; in `.../feature/settings/AccountBackupScreen.kt` draw `AutoBackupSection` between `AccountCard` and `BackupCard` when `state.autoBackup != null`, wire `onEnabledChange = { onEvent(AccountBackupUiEvent.SetAutoBackupEnabled(it)) }` and `ConfirmAutoBackup` in the dialog `onConfirm`, and pick the signed-out explainer string by `state.autoBackupAvailable`. `when` over events and dialogs must stay exhaustive (depends on T056, T057).
- [ ] T059 [US4] Run `./gradlew :feature:settings:testAndroidHostTest :shared:testAndroidHostTest :androidApp:assembleDebug --console=plain -q` (once with the flag off, once with `-Pquestlog.autoBackupAvailable=true`) and `.\gradlew.bat :shared:desktopTest --console=plain -q`.

**Checkpoint**: feature complete and reachable behind the flag. Propose a commit.

---

## Phase 8: Polish & Cross-Cutting Concerns

- [ ] T060 [P] Update `core/data/CLAUDE.md` "Backup" section: add the automatic-backup rules (safety checks run under `operationLock` in `backUpAutomatically()`; the record and pairing are written by backUp/restore/deleteBackup; a restore writes its record inside `replaceUserData`'s transaction; `AutoBackupCoordinator` owns the window and retry policy and is started from the three entry points), and correct the line "`dataModule` also registers an application-scoped `CoroutineScope` for this feature only" so it no longer says it is for the translation download alone. Instructions, not a changelog.
- [ ] T061 [P] Update `core/database/CLAUDE.md`: add `BackupSyncRecordEntity` ("backup_sync_record", single row, fixed key `0`) and `PairedAccountEntity` ("backup_paired_accounts") to the naming list, and amend the `UserDataDao` paragraph: `replaceUserData` also writes the restore's `BackupSyncRecordEntity` through `BackupSyncDao.recordRestore`, and does not clear the two new tables.
- [ ] T062 [P] Add the `isOnline` row to `specs/010-kmp-migration/contracts/platform-contracts.md` (under `NetworkStatusProvider`, Android and iOS columns) and to `specs/020-desktop-app/contracts/desktop-platform-contracts.md` (line for `NetworkStatusProvider`, desktop polling), using the table in contracts/auto-backup-contracts.md.
- [ ] T063 [P] Remove the "Continuous automatic backup to Firebase on data changes" entry from `docs/backlog.md` (shipped behind the flag; history belongs in git). Keep the "Pro feature unlock system" entry and add one line there: "the automatic backup reads `AutoBackupAvailability`; rebind it when this lands". Do not touch the "Restore the backup automatically on sign-in" entry.
- [ ] T064 [P] In `docs/tech-debt.md` update the "The cloud backup has no reminder" entry: the last-backup timestamp the reminder needed now exists on the device (`backup_sync_record`), so say that and keep the rest of the entry. Do not mark it resolved.
- [ ] T065 [P] Correct the two spec wordings the planning found (research R13) in `specs/024-continuous-auto-backup/spec.md`: User Story 1 acceptance scenario 2 and FR-001 ("order"): lists have no order today, so remove "reorder" and "order" from the list of changes; the Assumptions bullet "Last-backup time" must say the time is **not** stored on the device by spec 016, and that this feature adds it. Add no new clarification session.
- [ ] T066 Run the full local gate: `./gradlew test --console=plain -q`, `./gradlew :androidApp:assembleDebug` with the flag off and with `-Pquestlog.autoBackupAvailable=true`, `.\gradlew.bat :shared:desktopTest`. Report any failure verbatim; do not weaken a test.
- [ ] T067 Walk quickstart.md §3 rows 1–23 on Android with the flag on and record pass/fail/not run for each in the PR description. Rows that need a second account, a second device, a revoked token or an hour of use may stay "not run" and must be reported as such.
- [ ] T068 **Mac only, report "not run" on Windows**: `./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 -q` and the `xcodebuild` command from `CLAUDE.md`, then quickstart rows 1–5, 8, 10 on the simulator. Apple sign-in limits in `docs/tech-debt.md` still apply.
- [ ] T069 Desktop: quickstart rows 3, 4, 8 on `:desktopApp` with the flag on, including the 15 s connectivity poll for row 8.

---

## Dependencies & Execution Order

### Phase dependencies

- **Phase 1 (Setup)**: none.
- **Phase 2 (Foundational)**: after Phase 1. Blocks every story.
- **Phase 3 (US5)**: after Phase 2. Blocks US1 (the coordinator calls `backUpAutomatically()`), so US5 comes first.
- **Phase 4 (US1)**: after Phase 3.
- **Phase 5 (US2)**: after Phase 4 (it edits `AutoBackupCoordinator.kt`).
- **Phase 6 (US3)**: after Phase 5 for the coordinator change (T049); T042–T047 (connectivity) can start after Phase 2.
- **Phase 7 (US4)**: T051–T054 and T057 can start after Phase 2; T056 and T058 need the controller from Phase 4. It needs no change from US2 or US3.
- **Phase 8 (Polish)**: after the stories that are shipped.

### Within the foundational phase

- T003–T005 → T006; T007–T009 → T010; T011, T012 → T013 → T014; T015 → T016, T018; T016 → T017; T013, T015 → T019 → T020; T009 → T021 → T022; T008 → T023; T004, T019 → T024; T021, T023 → T025.

### Parallel opportunities

- T003, T004, T005; T007, T008, T009; T011, T012, T015; T016 with T021 and T023; T017 and T022.
- T030 with T032; T035, T036, T037 after T034.
- T042 → T043, T044, T045, T046 all together.
- T051, T052 and T057; the documentation tasks T060–T065 all together.

### Parallel example: Phase 2 foundation

```text
Task: "T003 AutoBackupPauseReason.kt"   Task: "T004 AutoBackupOutcome.kt"   Task: "T005 AutoBackupStatus.kt"
Task: "T011 BackupSyncRecordEntity.kt"  Task: "T012 PairedAccountEntity.kt"  Task: "T015 fingerprint row types"
```

---

## Implementation Strategy

### MVP first (US5 + US1)

1. Phases 1 and 2, then US5 (the safety rules), then US1 (the coordinator). 
2. **Stop and validate** with `./gradlew test` and quickstart rows 3, 4, 5, 10, 11, 17 using a debug-only switch value.
3. The feature has no UI until US4, and no connectivity retry until US3: that is acceptable because the flag stays `false` in git, so no user can reach a half-built state.

### Incremental delivery

1. Foundation → US5 → US1: the engine works and is safe.
2. US2: grouping and bounds (needed before real use: without it every change is one upload).
3. US3: offline behaviour.
4. US4: the user can see and control it. Only now is it worth turning the flag on for a build.

Each step leaves Android building and `./gradlew test` green, so work can pause after any checkpoint.

## Notes

- [P] tasks touch different files and depend on no unfinished task.
- `AutoBackupCoordinator.kt` is edited by T033, T040 and T049 in order. Do not run them in parallel.
- `BackupRepositoryImpl.kt` is edited by T020, T024 and T028 in order.
- The iOS source sets cannot be compiled on Windows. Say so instead of assuming.
- Do not stage `core/database/build/` or any `**/build/generated/**` output.
