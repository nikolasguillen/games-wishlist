# Research: Continuous Automatic Backup

Decisions taken while planning `specs/024-continuous-auto-backup`. Each entry records what was chosen, why, and what
was weighed. Facts about the current code were read from the source on 2026-12-07.

## What exists today (the starting point)

- `BackupRepositoryImpl` (`:core:data`) writes every part first and the manifest last, under one `Mutex`
  (`operationLock`) shared by `backUp()`, `restore()` and `deleteBackup()`. It is a `singleOf`.
- `BackupInfo(createdAt, listCount, gameCount)` is built **only from the cloud manifest**. Nothing about backups is
  stored on the device: no last-backup time, no device id, no record of which account the device last backed up to.
- `UserDataDao.hasUserData()` counts a device with only the seeded default list as empty (known gap,
  `docs/tech-debt.md`).
- User-owned data lives in five Room tables: `wishlists`, `default_wishlist`, `game_list_cross_ref`,
  `owned_platforms` and the user columns of `games` (`status`, `priority`, `notes`). Room's `InvalidationTracker` is
  not used anywhere yet.
- `NetworkStatusProvider` (`:core:common`) only answers `isUnmeteredNetworkAvailable` on demand. No platform exposes
  connectivity as a stream.
- `dataModule` binds one application-wide `CoroutineScope(SupervisorJob() + Dispatchers.Default)`, already used by
  `ReleaseRefreshRunner`, the iOS and desktop schedulers and `ReleaseReminderCoordinator`.
- The app runs on **three platforms with cloud backup**: Android and iOS (Firebase through GitLive) and desktop
  (Firebase's REST API, spec 020). FR-015's "every platform that offers cloud backup" means all three.

## R1. Change detection: Room invalidation plus a fingerprint of the user's data

**Decision**: `UserDataDao` exposes `observeUserDataInvalidations(): Flow<Unit>`, built on
`database.invalidationTracker.createFlow("wishlists", "default_wishlist", "game_list_cross_ref", "owned_platforms",
"games")`. An invalidation is only a hint. Whether the data changed is decided by comparing a **fingerprint** of the
user-owned fields (R2) with the fingerprint recorded at the last backup or restore this device made for the signed-in
account (R3). A pending change is therefore not stored as a flag: it is `current fingerprint != recorded fingerprint`.

**Rationale**:
- It catches every write path, including ones added later, without each repository method having to remember to
  signal.
- Writes outside the backup's scope that touch the same tables (`refreshGameDetail` stamping `lastViewedAt`, the
  release-date refresh, the platform catalogue sync) change no fingerprint field, so they start no backup (FR-002).
- A restore records the restored data's fingerprint before it releases the lock, so the data it writes never counts
  as a change (FR-006).
- "Pending" survives the app being closed for free (FR-013). It also covers changes made while the switch was off
  (FR-001a) and an app killed mid-backup: at the next start the fingerprints still differ.
- A change that is undone before the backup runs (toggle a game on and off) produces no backup.

**Alternatives considered**:
- *Explicit signals from `GameRepositoryImpl`'s nine write methods* (the backlog's first idea). It is precise, but a
  future write path that forgets to signal silently stops backing up. It also needs extra care to exclude restore,
  and it cannot tell that the app was closed with something unsaved without a persisted flag.
- *Invalidation alone, no fingerprint*. A detail view or a release-date refresh would upload the whole collection,
  breaking FR-002 and SC-007.
- *Comparing the full snapshot JSON*. It is correct but reads every saved game with all its relations on every
  invalidation. The fingerprint reads only the user columns.

## R2. The fingerprint

**Decision**: a 64-bit FNV-1a hash of a canonical UTF-8 string built from:
- every list's `id`, `name`, `description`, `icon` and `coverImagePath`, sorted by id
- the default list id
- every membership `(gameId, listId)`, sorted
- every owned platform id, sorted
- every saved game's `id`, `status`, `priority` and `notes`, sorted by id

"Saved game" uses the **same predicate** as `UserDataDao.readSavedGames` (a membership, or a status, or a priority),
so the fingerprint covers exactly what a backup covers.

- `UserDataDao` gains `readUserDataFingerprintRows(): UserDataFingerprintRows`, a light `@Transaction` read of only
  those columns.
- `backUp()` derives the same `UserDataFingerprintRows` from the `UserDataRows` it is about to upload. The recorded
  fingerprint therefore always describes exactly the data that was backed up, even when the user edits during the
  upload.
- The hash is a pure `internal` function in `:core:data` (`backup/UserDataFingerprint.kt`), tested on the JVM.
- The cover is covered by its path: `WishlistCoverImageStorageImpl.persist` writes every new cover to a fresh
  `UUID` file name, so changing a cover always changes the path.

**Rationale**: the fingerprint needs no cryptographic strength, only a negligible chance of a false "unchanged". FNV-1a
64 is ten lines of common Kotlin and needs no new dependency. A collision would delay a backup until the next change.
It would never lose data, because the previous backup stays intact.

**Alternatives considered**:
- *SHA-256 through okio*: okio is not a dependency of `:core:data`, and adding one for this buys nothing.
- *`String.hashCode()`*: only 32 bits.
- *Storing the canonical string itself*: notes can be long. It would duplicate user data into a second table.

## R3. What the device remembers: a backup record and paired accounts, in Room (owner, 2026-12-07)

**Decision**: two new Room entities, read and written through a new `BackupSyncDao`:
- **`BackupSyncRecordEntity`** (`backup_sync_record`, one row, fixed primary key `0`, like `default_wishlist`):
  `accountId`, `fingerprint`, `createdAtEpochMillis`, `listCount`, `gameCount`. It describes the last backup this
  device made, or the last backup it restored, for one account.
- **`PairedAccountEntity`** (`backup_paired_accounts`, primary key `accountId`): one row per account this device has
  been brought together with (FR-008). It is rows, not a list column, which the database rules require.

Neither table is user data: they are not in `UserDataRows` or the snapshot, `replaceUserData` does not clear them, and
the invalidation flow of R1 does not watch them, so writing the record never triggers a backup.

The automatic-backup switch and its one-time consent are user preferences, so they stay in DataStore, in a separate
`AutoBackupPreferenceStore` (R10).

**Rationale**:
- The record lives and dies with the database it describes. A database that is deleted or recreated (a destructive
  migration while the app is unpublished) forgets the pairing in the same moment, so an empty device can never be
  "paired" with an account it holds nothing of.
- **A restore writes its record in the same transaction as the data.** `UserDataDao.replaceUserData` takes the record
  and calls `BackupSyncDao.recordRestore` before it commits. The fingerprint is computed from the rows being restored.
  The coordinator cannot see the restored tables changed while the record still describes the old data, so FR-006
  holds without any ordering trick. With a separate store, a commit and a write would have been two steps.
- The record gives Settings a last-backup time that needs no network (FR-017). It is the device-stored timestamp the
  backup-reminder entry in `docs/tech-debt.md` was waiting for.

**Cost, accepted by the owner**: it is an entity change. Under `core/database/CLAUDE.md` that means no version bump
(it stays at 1 with the destructive fallback), a regenerated `schemas/…/1.json` committed in the same commit, and
existing development installs recreate their database on the next launch, losing local data.

**Alternatives considered**: *the existing `settings` DataStore*. It needs no schema change, but a database deleted
on its own would keep the pairing, and a restore would be two writes (Room, then DataStore) with a window between them.

**Edge**: the restore's fingerprint comes from the rows before they are written. If a restored row set reads back
differently (for example a game the saved-game predicate would not select), the next local check sees a difference and
makes one extra, harmless backup. It never loses data.

## R4. Pairing rules (FR-008, clarification of 2026-12-07)

**Decision**:

| Event | Effect on pairing |
|---|---|
| Successful restore from account A (Settings, or the welcome sign-in step of spec 023) | A is paired. **Every other account is unpaired**, because the device now holds A's data. |
| Successful manual backup to A (after whichever confirmation applies today) | A is paired. |
| Successful automatic backup to A | A is paired. This can only happen when A was paired or had no backup. |
| Sign-out | Nothing changes. The pairing survives, as clarified. |
| Account A deleted | A is unpaired and its backup record cleared. |

An automatic backup to A runs only when A is paired, **or** A's manifest does not exist (FR-008, US5 scenario 3).

**Rationale**: the rule "restore unpairs the others" closes a hole the clarification would otherwise open. Suppose
the device is paired with A, then signs in to B and restores B's data, then signs back in to A. Without the rule, it
would upload B's data over A's backup automatically.

## R5. The safety rules live in the repository, under the existing lock

**Decision**: `BackupRepository` gains `backUpAutomatically(): AppResult<AutoBackupOutcome>`. Inside
`operationLock`, in this order:
1. Signed out → `NotSignedIn`.
2. The account is being deleted (R11) → `NotSignedIn`.
3. Light fingerprint read. Equal to the record for this account → `AlreadyUpToDate`, with no network call.
4. `hasUserData()` is false → `NothingToBackUp` (FR-009).
5. Not paired → read the manifest. It exists → `NotPaired`. None → continue.
6. The same private routine as the manual `backUp()`, which writes the record and the pairing on success →
   `BackedUp(info)`.

**Rationale**:
- A manual backup or a restore that ran while the automatic one waited for the lock has already written the record.
  So the automatic one finds `AlreadyUpToDate` and does nothing, instead of re-uploading (FR-005, "never clash").
- Every rule that protects the cloud copy sits in one class, next to the existing manual safeguards. It is tested
  with the existing `FakeCloudBackupStore` and `FakeCloudAuth`.

**Alternatives considered**: *the coordinator checks pairing and calls `backUp()`*. That is check-then-act across the
lock: a restore between the check and the call would be followed by an upload the rules did not approve.

## R6. `AutoBackupCoordinator`: triggers, the 5-second window and the 60-second ceiling

**Decision**: a `commonMain` class in `:core:data` (`backup/AutoBackupCoordinator.kt`). It implements the domain
contract `AutoBackupController` (`start()`, `state`) and runs in the application scope. Like
`ReleaseReminderCoordinator`, `start()` is idempotent. It is called once from each entry point:
- `QuestLogApp.onCreate` (Android, which already depends on `:core:domain`)
- `startQuestLog` (iOS)
- `startQuestLogDesktop` (desktop)

How it works:
- **Active** only while availability (R9) is on, the switch is on and an account is signed in. It follows
  `combine(availability, enabled, account)` with `collectLatest`, so becoming inactive cancels whatever is waiting.
- **Triggers** feed one conflated channel:
  - the user-data invalidations (R1)
  - becoming active (the app start, the switch turned on, a sign-in)
  - the connection coming back (R7)
- **On a trigger** it runs the cheap local check (fingerprint vs record):
  - Equal → `UpToDate`.
  - Different → `Pending`. A backup is due 5 s after the **last** trigger, and never later than 60 s after the
    **first** pending one (FR-003, FR-004).
- **When the backup is due** → `Saving` → `backUpAutomatically()` → the status from the outcome (R8).
- **Attempts run one at a time** in the coordinator's loop. A change during an attempt is a trigger like any other,
  so it becomes one follow-up backup, never one per change (FR-005, "bulk changes" edge case).

The 60-second ceiling is the spec's working figure, now fixed. A bulk import that never pauses gets one backup a
minute at most, which keeps SC-007 (≤ 60 backups for 200 changes) and the Firestore free tier comfortable.

**Alternatives considered**:
- *`Flow.debounce`*: it has no maximum wait, so a continuous run would postpone the backup forever (FR-004).
- *A WorkManager job per change on Android*: it is Android-only. It would also need its own debounce, and it adds
  nothing while the app is open (R12).

## R7. Connectivity: `NetworkStatusProvider` gains a stream

**Decision**: the existing contract in `:core:common` gains one member, `val isOnline: Flow<Boolean>`. The coordinator
treats a `false → true` transition as a trigger.

| Platform | Implementation |
|---|---|
| Android | `callbackFlow` over `ConnectivityManager.registerDefaultNetworkCallback`: `true` when the default network has `NET_CAPABILITY_INTERNET` and `NET_CAPABILITY_VALIDATED`. `ACCESS_NETWORK_STATE` is already declared. |
| iOS | The `nw_path_monitor` the class already runs also publishes `status == satisfied` into a `MutableStateFlow`. |
| Desktop | Polls every 15 s for a network interface that is up, not loopback and has an address. The JVM has no change callback. |

All three use `distinctUntilChanged()`. SC-003 (backed up within 30 s of being online again) then holds:
- Android and iOS: about 5 s (the window).
- Desktop: at most 20 s.

**Rationale**: extending the existing contract keeps one network-status capability per platform, and the iOS monitor
already exists. Retrying on a timer instead would either miss SC-003 or poll Firestore while offline, draining the
battery.

## R8. Outcomes, statuses and retries

| Outcome of `backUpAutomatically()` | Status shown | Retried |
|---|---|---|
| `BackedUp(info)` | `UpToDate` + the new last-backup time | n/a |
| `AlreadyUpToDate` | `UpToDate` | n/a |
| `NothingToBackUp` | `Paused(NOTHING_TO_BACK_UP)` | on the next change |
| `NotPaired` | `Paused(ACCOUNT_HAS_OTHER_BACKUP)` | after a restore or manual backup pairs the account, or on the next change |
| `Failure(NoNetwork / RequestTimeout)` | `WaitingForConnection` | when the connection returns, on the next change, at the next start |
| `Failure(NotSignedIn)`, the session expired | `Failed(NotSignedIn)`, shown as "sign in again" | only on the next change or the next start (FR-014) |
| `Failure(BackupTooLarge)` | `Failed(BackupTooLarge)` | only on the next change or the next start (FR-014) |
| `Failure(anything else)` | `Failed(error)` | on the next change, the next start, or the connection returning |

- There is no timer-driven retry anywhere, so a failure that retrying will not fix never loops.
- "Does not retry on every change" (the too-large edge case) is read as "never in a tight loop": the next change is
  still a legitimate retry, because removing games may bring the collection back under the limit, and the window
  groups changes.
- No status ever opens a dialog, a snackbar or a sound (FR-012). The status is only read in Settings.

## R9. Availability: one Gradle property, read through one domain contract

**Decision**:
- **Domain** (`:core:domain`): `interface AutoBackupAvailability { fun observeAvailable(): Flow<Boolean> }`. It is the
  only place that decides availability (FR-022a).
- **Data** (`:core:data`): `BuildFlagAutoBackupAvailability` implements it as `flowOf(AutoBackupBuildFlags.AVAILABLE)`.
  `AutoBackupBuildFlags` is an `internal object` generated by the `buildconfig` plugin (already used by `:core:network`
  and `:core:cloud`) from the Gradle property `questlog.autoBackupAvailable`.
- **The property** is declared in the committed `gradle.properties` as `false`. A developer turns it on with
  `-Pquestlog.autoBackupAvailable=true` or in `~/.gradle/gradle.properties`, which the Xcode build also reads.
- **When it is off**: the coordinator never activates, and Settings shows neither the switch nor the status, whatever
  the stored switch value is.

**Rationale**:
- The contract is a `Flow` so that the later Pro unlock system (remote, IAP-backed, can change mid-session) replaces
  the binding and nothing else.
- A committed property makes the release decision visible in git: turning the feature on is a one-line commit.

**Alternatives considered**:
- *`local.properties`*, like the IGDB keys: it is invisible in review, and a release would depend on the machine that
  built it.
- *`isDebugBuild`*: it would ship the feature in every debug build and keep it out of every release, which is not the
  decision the spec records.

## R10. The switch and the one-time consent (FR-016, FR-023, clarification of 2026-12-07)

**Decision**: `AutoBackupPreferenceStore` in `:core:domain/settings/`, the same shape as the other three preference
stores. It holds two DataStore keys:
- `auto_backup_enabled` (default `false`)
- `auto_backup_consent_accepted`, set to `true` the first time the switch is turned on

`AccountBackupViewModel` decides the flow:
- Turning the switch on with no consent recorded opens `AccountBackupDialog.ConfirmAutoBackup` (a `CustomAlertDialog`).
  Confirming enables the switch and records consent; cancelling leaves it off.
- Once consent is recorded, turning the switch on needs no confirmation.
- Both keys are device-wide, not per account, as the spec's "per device" says.

## R11. Cancellation, sign-out and account deletion

- **Sign-out**: the account becomes `null`, the coordinator's `collectLatest` cancels a waiting window and an attempt
  in flight. Cancelling between parts leaves the previous manifest, and so the previous backup, intact. The orphaned
  parts are swept by the next backup.
- **Switch off** (FR-020): a waiting window is cancelled. An attempt already in `backUpAutomatically()` runs to its end,
  because the attempt is launched in the application scope rather than in the cancelled branch.
- **Account deletion** (`DeleteAccountUseCase`: reauthenticate → `deleteBackup` → `deleteAccount`): without a guard,
  an automatic backup could slip in after the backup is deleted and before the account is, and find "no backup yet".
  `deleteBackup()` therefore adds the account to an in-memory set of accounts being deleted, which
  `backUpAutomatically()` refuses. It also unpairs the account and clears its record. The set clears when the account
  signs out.

## R12. No closed-app background work in this version

**Decision**: no platform schedules a backup while the app is closed. A change left pending is backed up the next
time the app is open (FR-013, FR-015).

**Rationale**:
- On Android and desktop the process usually stays alive for a while after the last screen is left, and the
  coordinator keeps running in it.
- iOS gives no reliable background time for an upload. Its `BGAppRefreshTask` runs at most about once a day.
- The spec makes extra background scheduling a plan-level improvement, not a requirement.

A WorkManager one-shot with a `CONNECTED` constraint is the natural follow-up for Android.

## R13. Where the spec and the code disagree

- **List order**: US1 scenario 2 says "reorder a list", but `ListEntity` has no order column, so lists cannot be
  reordered today. The scenario covers nothing until that exists. If it is ever added as a column of `wishlists`, R1
  catches it with no change here, but the fingerprint (R2) must include it.
- **Last-backup time**: the spec's Assumptions say the time "is already kept for the manual backup (spec 016)". It is
  not: it is read from the cloud manifest. This plan adds the device-side record (R3), and the manual backup writes it
  too.
- **The signed-out explainer** says "Nothing is backed up unless you tap Back up now", which becomes untrue with the
  feature available. A second string is shown when availability is on.

## R14. The Settings surface

**Decision**: a new `AutoBackupSection` composable in `:feature:settings`, placed between `AccountCard` and
`BackupCard` and shown only when the ViewModel's `autoBackup` model is non-null (available and signed in). It is a
`CustomContentCard` with:
- the title
- the status line (`UiText`)
- a Material `Switch`

`BackupCard` keeps "Back up now" and "Restore" unchanged (FR-018). Its "Last backup" line shows the newer of two
times: the cloud manifest's, and the device record's (R3).

No existing component fits:
- `SettingsRow` is built for the edge-to-edge `SettingsGroup`.
- The only other `Switch` sits inside `GameListRow`, which is a game row.

## R15. Status while nothing is known yet

**Decision**: the coordinator starts in `Checking`. The first local check runs as soon as the coordinator is active,
with no network and no window, so the status settles within a database read. `Checking` shows no status line.
