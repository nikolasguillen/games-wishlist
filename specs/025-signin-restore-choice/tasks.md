---

description: "Task list for restore on sign-in, with a choice when the device has data"
---

# Tasks: Restore on Sign-in, with a Choice When the Device Has Data

**Input**: Design documents from `specs/025-signin-restore-choice/`

**Prerequisites**: plan.md, spec.md, research.md (R1–R12), data-model.md, contracts/signin-backup-contracts.md,
quickstart.md

**Tests**: included. The constitution (Principle V) requires a JVM test for new use-case, ViewModel and mapper logic,
and the plan lists the cases. Each story's tests come right after the code they cover, in the same phase.

**Organization**: grouped by user story. Execution order is **US1 → US3 → US2 → US4**:
- **US1** (P1) wires the decision into the sign-in.
- **US3** (P2) only adds tests for the quiet cases; it is small and needs US1's wiring, so it comes next.
- **US2** (P1) adds the choice dialog.
- **US4** (P1) adds retry to every failure. Until US4, a failure is reported without a retry, which is already
  safe: nothing is written.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependency on an incomplete task)
- **[Story]**: US1–US4, from `spec.md`
- All paths are repo-relative. Abbreviations used below:
  - `MODEL` = `core/model/src/commonMain/kotlin/com/nikolasguillen/questlog/core/model`
  - `DOMAIN` = `core/domain/src/commonMain/kotlin/com/nikolasguillen/questlog/core/domain`
  - `DATA` = `core/data/src/commonMain/kotlin/com/nikolasguillen/questlog/core/data`
  - `DATA_TEST` = `core/data/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/data`
  - `SETTINGS` = `feature/settings/src/commonMain/kotlin/com/nikolasguillen/questlog/feature/settings`
  - `SETTINGS_TEST` = `feature/settings/src/androidHostTest/kotlin/com/nikolasguillen/questlog/feature/settings`
  - `STRINGS` = `feature/settings/src/commonMain/composeResources/values/strings.xml`
- Windows: use `.\gradlew.bat` where a command says `./gradlew`.

## Rules that apply to every task

- **One type per file**, except a `sealed` hierarchy keeps its direct implementations in its own file. Types in
  `:core:model` have no Android or Compose dependency. UI-layer models end in `UiModel`.
- **`commonMain` never imports `android.*` or `java.*`.**
- **Every user-visible string is a resource**, wrapped as `UiText` in UiState and UiModels.
  - Compose resources: each resource needs its own import, format arguments are positional (`%1$s`), and quotes are
    written plainly (`core/ui/CLAUDE.md`).
  - This module's `Res` is imported bare; `:core:ui`'s is aliased `CoreUiRes`.
- **No new write path** (FR-017): the device and the cloud are written only through the existing
  `RestoreBackupUseCase` and `BackUpUseCase`.
- **Android must build and `./gradlew test` must pass at every checkpoint.** Never delete or weaken a test.
- **Do not commit.** The owner reviews and approves each commit (`CLAUDE.md`, "Git"). Each checkpoint is a natural
  commit point to propose, in `type(scope): subject` form.
- Comments and KDoc are in English and explain *why*, in the style of the surrounding code.

---

## Phase 1: Setup

No setup: no new module, dependency, plugin, flag or schema (plan, Technical Context).

---

## Phase 2: Foundational (blocks every story)

**Purpose**: the facts, the rule and its registration (research R1–R4). Nothing here changes behaviour: no screen
calls the use case yet.

### Model (`:core:model`)

- [X] T001 [P] Create `MODEL/LocalDataSummary.kt`: `data class LocalDataSummary(val gameCount: Int, val listCount: Int, val ownedPlatformCount: Int, val hasUserData: Boolean)`. KDoc per data-model.md:
  - `gameCount` uses the same saved-game predicate as the backup's game count.
  - `listCount` includes the default wishlist.
  - `hasUserData` is `UserDataDao.hasUserData()`, "the only 'no data' rule", and inherits the seeded-default-list
    limit in `docs/tech-debt.md`.
- [X] T002 Create `MODEL/BackupComparison.kt`: `data class BackupComparison(val cloud: BackupInfo?, val pairedWithAccount: Boolean, val local: LocalDataSummary)`. KDoc: the facts read together under the backup lock right after a sign-in; `cloud` is "`null` when it has none" (depends on T001).
- [X] T003 Create `MODEL/SignInBackupDecision.kt`: `sealed interface SignInBackupDecision` with, in the same file, `data object NothingToDo`, `data class RestoreWithoutAsking(val cloud: BackupInfo)` and `data class AskUser(val local: LocalDataSummary, val cloud: BackupInfo)`. KDoc each case with its "When (in this order)" row from data-model.md (depends on T001).

### Repository (`:core:domain` contract, `:core:data` implementation)

- [X] T004 Add `suspend fun compareWithCloud(): AppResult<BackupComparison>` to `DOMAIN/repository/BackupRepository.kt`, with the KDoc from contracts §1: read-only, under the same lock as backing up and restoring; `NotSignedIn` for a signed-out caller (depends on T002).
- [X] T005 Implement `compareWithCloud()` in `DATA/repository/BackupRepositoryImpl.kt` (depends on T004):
  - **Under `operationLock.withLock`**, in this order:
    1. `currentUid()`, or `AppResult.failure(RepositoryError.NotSignedIn)`.
    2. `cloudBackupStore.readManifest(uid)`, read first so an offline device fails before any local read.
    3. `backupSyncDao.isPaired(uid)`.
    4. `userDataDao.hasUserData()`.
    5. `userDataDao.readUserDataFingerprintRows()`, mapped to `LocalDataSummary(gameCount = savedGames.size,
       listCount = lists.size, ownedPlatformCount = ownedPlatformIds.size, hasUserData = …)`.
  - **Result**: `AppResult.success(BackupComparison(manifest?.toBackupInfo(), paired, local))`.
  - **Errors**: wrap the whole body in `try { … } catch (e: Exception) { AppResult.failure(e.toRepositoryError()) }`,
    as the other members do; `toRepositoryError()` rethrows `CancellationException`.
  - **Writes nothing**, and never touches `deletingAccountIds`.
- [X] T006 Add `compareWithCloud()` to `DATA_TEST/backup/FakeBackupRepository.kt`, returning a settable `var comparison: AppResult<BackupComparison>` that defaults to `AppResult.success(BackupComparison(cloud = null, pairedWithAccount = false, local = LocalDataSummary(0, 1, 0, hasUserData = false)))`. It is needed only so the fake still implements the interface (depends on T004).
- [X] T007 Add `compareWithCloud()` cases to `DATA_TEST/repository/BackupRepositoryImplTest.kt`, using its existing fixtures (`FakeCloudAuth`, `FakeCloudBackupStore`, `FakeBackupSyncDao`, mocked `UserDataDao`, `givenDeviceData`, `givenExistingBackup`). Stub `readUserDataFingerprintRows()` with known sizes. Cases (depends on T005):
  - **Signed out** → `NotSignedIn`, with no store call.
  - **Offline** (the store throws its connectivity exception) → `NoNetwork`, and neither `isPaired` nor
    `hasUserData` is read.
  - **No manifest** → `cloud == null`.
  - **A manifest** → `cloud` carries its time and counts.
  - **Pairing** follows the fake DAO for the signed-in uid only; pairing another uid gives `false`.
  - **Local side**: `local` holds the three sizes, and `hasUserData` follows the DAO.
  - **No writes**: no part, manifest, record or pairing written, and `replaceUserData` never called.
  - **Lock**: a call started while a `backUp()` is suspended inside the store sees that back-up's manifest and
    pairing when it completes.

### Use case (`:core:domain`)

- [X] T008 Create `DOMAIN/usecase/backup/DecideSignInBackupUseCase.kt`, `class DecideSignInBackupUseCase(private val backupRepository: BackupRepository)` with `suspend operator fun invoke(): AppResult<SignInBackupDecision>`, and register it with `factoryOf(::DecideSignInBackupUseCase)` next to the other backup use cases in `DOMAIN/di/DomainKoin.kt` (depends on T003, T004).
  - It maps `compareWithCloud()` with `AppResult.map` and the precedence table of contracts §2:
    `cloud == null` → `NothingToDo`; `pairedWithAccount` → `NothingToDo`; `!local.hasUserData` →
    `RestoreWithoutAsking(cloud)`; otherwise `AskUser(local, cloud)`.
  - KDoc: why a paired device is never asked (the "last backup wins" rule of specs 016 and 024), and that this is only
    for a sign-in from Account & backup (FR-002).
- [X] T009 Create `core/domain/src/androidHostTest/kotlin/com/nikolasguillen/questlog/core/domain/usecase/backup/DecideSignInBackupUseCaseTest.kt` (JUnit4 + MockK + `runTest`; KDoc header saying what it covers). Mock `BackupRepository`. Cases (depends on T008):
  - no backup → `NothingToDo`, for data/no-data and paired/unpaired;
  - backup and paired → `NothingToDo`, with and without data;
  - backup, unpaired, no data → `RestoreWithoutAsking` carrying the cloud info;
  - backup, unpaired, data → `AskUser` carrying both sides unchanged;
  - `Failure(NoNetwork)` → the same failure.

**Checkpoint**: `./gradlew :core:domain:testAndroidHostTest :core:data:testAndroidHostTest --console=plain -q` and
`./gradlew test` (KoinGraphTest). Commit point (e.g. `feat(domain): decide what a sign-in does with the cloud backup`).

---

## Phase 3: User Story 1 — Signing in on an empty device brings my data back (Priority: P1) 🎯 MVP

**Goal**: a sign-in from Account & backup on a device with no user data restores the account's backup with no
question, and says what came back (FR-001, FR-005, FR-014, FR-015, FR-016).

**Independent Test**: quickstart §3 row 1. With account A holding 30 games in 4 lists, a cleaned device signs in and,
with no other tap, ends with "Your backup is back on this device: 30 games in 4 lists", the lists on the device, the
card showing A's backup, and the automatic status **Up to date**.

- [X] T010 [P] [US1] Add to `STRINGS`, next to the other `account_backup_*` strings:
  - `account_backup_restoring_title` ("Restoring your backup").
  - `account_backup_restored_message` ("Your backup is back on this device: %1$s in %2$s.").
  - `account_backup_restore_failed_message` ("Your backup couldn't be restored. Nothing on this device was changed.
    %1$s").
- [X] T011 [US1] Add two mappers to `SETTINGS/mapper/AccountBackupUiMapper.kt`, each with a one-line KDoc (depends on T010):
  - `internal fun BackupInfo.toRestoredUiText(): UiText`: a `UiText.StringResource(Res.string.account_backup_restored_message, …)`
    whose two arguments are `UiText.PluralResource(Res.plurals.account_backup_summary_games, gameCount, gameCount)`
    and `UiText.PluralResource(Res.plurals.account_backup_summary_lists, listCount, listCount)`.
  - `internal fun RepositoryError.toRestoreFailedUiText(): UiText`: the failure string with `toUiText()` as `%1$s`.
- [X] T012 [US1] In `SETTINGS/components/AccountBackupDialogs.kt` `AccountChangeDialog`, map `CloudOperation.RESTORE` to `Res.string.account_backup_restoring_title`, explicitly, above the `else` branch that names sign-out. Add previews `RestoringDialogPreview` (running) and `RestoredDialogPreview` (with an outcome), and update the file's KDoc: the dialog now also reports the restore or back-up that follows a sign-in (depends on T010).
- [X] T013 [US1] Wire the decision into the sign-in in `SETTINGS/AccountBackupViewModel.kt` (depends on T008, T011):
  - **Constructor**: add `private val decideSignInBackupUseCase: DecideSignInBackupUseCase` as the last parameter.
    `viewModelOf` in `ViewModelModule.kt` needs no edit.
  - **Sign-in success**: still inside the same `launchOperation(CloudOperation.SIGN_IN)` block, call a new
    `private suspend fun followUpSignIn()` instead of finishing at once. The dialog stays
    `AccountChange(SIGN_IN)` running while the backup is checked.
  - **`followUpSignIn()`** maps the decision:
    - `Failure` → `finishAccountChange(SIGN_IN, error.toUiText())`. US4 replaces this with the retryable text.
    - `NothingToDo` → `finishAccountChange(SIGN_IN, signed_in_message)`, as today.
    - `RestoreWithoutAsking` → `restoreAfterSignIn()`.
    - `AskUser` → for now the same as `NothingToDo`, with a `// Replaced by the choice dialog (US2)` comment. Nothing
      is written, which is today's behaviour.
  - **`restoreAfterSignIn()`**: set `dialog = AccountChange(RESTORE)` (running), call `restoreBackupUseCase()`, then:
    - `Success` → `showBackup(data)` and `AccountChange(RESTORE, data.toRestoredUiText())`.
    - `Failure` → `AccountChange(RESTORE, error.toRestoreFailedUiText())`.
    - **No `ConfirmRestore`, and no `hasLocalUserDataUseCase()` call**: the use case already decided.
  - **Scope**: only the `SignIn` event reaches `followUpSignIn()`; `onAccountChanged`, account deletion and sign-out
    never do (FR-002). Comment why in the style of the file.
- [X] T014 [US1] Extend `SETTINGS_TEST/AccountBackupViewModelTest.kt` (depends on T013):
  - **Fixtures**:
    - Add `private val decideSignInBackupUseCase = mockk<DecideSignInBackupUseCase>()`, stubbed in `setUp()` to
      `AppResult.success(SignInBackupDecision.NothingToDo)` so every existing test keeps its meaning.
    - Pass it last in `viewModel()`.
    - Extend the class KDoc with the sign-in follow-up.
  - **New tests**:
    - `RestoreWithoutAsking` → `restoreBackupUseCase` called exactly once, no `ConfirmRestore` shown at any point, and
      `hasLocalUserDataUseCase` never called.
    - While the restore is suspended, the dialog is `AccountChange(RESTORE)` running and `runningOperation` is set,
      so a `BackUp` or `SignOut` event is ignored (FR-016).
    - Restore success → the dialog is `AccountChange(RESTORE, outcome)` whose outcome equals `info.toRestoredUiText()`,
      and the card is `info.toUiModel()`.
    - Restore failure (`BackupFromNewerVersion`) → `AccountChange(RESTORE, error.toRestoreFailedUiText())`, the
      account still set, and `runningOperation` cleared.

**Checkpoint**: `./gradlew :feature:settings:testAndroidHostTest --console=plain -q`, `./gradlew test`,
`./gradlew :androidApp:assembleDebug`. Run quickstart §3 row 1 on a device. Commit point
(e.g. `feat(settings): restore the backup when signing in on an empty device`).

---

## Phase 4: User Story 3 — Nothing to bring back means nothing changes (Priority: P2)

**Goal**: an account with no backup, or a device already paired with the account, signs in exactly as today
(FR-003, FR-004, FR-002). The behaviour comes from T008 and T013; this phase proves it at the ViewModel.

**Independent Test**: quickstart §3 rows 2, 3 and 16.

- [X] T015 [US3] Add to `SETTINGS_TEST/AccountBackupViewModelTest.kt` (depends on T014):
  - `NothingToDo` → the dialog ends `AccountChange(SIGN_IN, signed_in_message)`, with no call to `restoreBackupUseCase`
    or `backUpUseCase`.
  - An account emitted by `observeAccountUseCase` without a `SignIn` event (already signed in when the screen opens,
    or signed in elsewhere) → `decideSignInBackupUseCase` is never called.
  - A sign-in that fails, or whose sheet is closed (`SignInCancelled`) → `decideSignInBackupUseCase` is never called.
  - `ConfirmDeleteAccount` with a successful deletion → `decideSignInBackupUseCase` is never called.

**Checkpoint**: `./gradlew :feature:settings:testAndroidHostTest --console=plain -q`. Run quickstart §3 rows 2, 3, 4
and 16. Commit point (it can be folded into the US1 commit).

---

## Phase 5: User Story 2 — Signing in on a device with its own data asks which side to keep (Priority: P1)

**Goal**: when both sides hold data, a dialog offers "Align to cloud" (first, preselected) or "Overwrite cloud", each
stating what it deletes with counts. "Decide later" writes nothing. Either choice pairs the device, and the automatic
backup's status clears at once (FR-006 to FR-015; research R5, R6, R8).

**Independent Test**: quickstart §3 rows 5–9. With 12 games in 3 lists on the device and A holding 30 games in 4 lists:
- the dialog shows both sides' counts and nothing is written until a confirm;
- dismissing writes nothing;
- each option leaves only its side's data on both the device and the cloud, and the status shows **Up to date**
  without another change.

### Automatic backup status (`:core:data`)

- [X] T016 [P] [US2] In `DATA/backup/AutoBackupCoordinator.kt` `runWhileActive()`, add a third collector: `launch { backupRepository.observeLastBackup().drop(1).collect { triggers.trySend(Unit) } }` (research R8).
  - `drop(1)`: the activation already sends one trigger, so existing timings do not change.
  - Comment why: a manual back-up or a restore writes only the device's record, which the invalidation flow ignores on
    purpose. Without this trigger, **Paused** would stay until the next change.
  - Extend the class KDoc's list of triggers.
- [X] T017 [US2] Add to `DATA_TEST/backup/AutoBackupCoordinatorTest.kt`, using the existing `FakeBackupRepository` (`lastBackup`, `pending`, `results`, `automaticCallTimes`) and virtual time (depends on T016):
  - Active and **Paused (account has another backup)**; set `pending = false` and emit a new `lastBackup`, as a
    manual back-up's record would → the status becomes `UpToDate`, with no `backUpAutomatically()` call.
  - Active; one change leads to one successful attempt, which also emits a new `lastBackup` → exactly one attempt in
    total, and the status is `UpToDate`.

### UI model and strings (`:feature:settings`)

- [X] T018 [P] [US2] Create `SETTINGS/model/BackupSide.kt`: `internal enum class BackupSide { ALIGN_TO_CLOUD, OVERWRITE_CLOUD }`. KDoc: one-way copies; `ALIGN_TO_CLOUD` is "first, and the default selection" because it never destroys the cloud data.
- [X] T019 [P] [US2] Create `SETTINGS/model/BackupChoiceUiModel.kt`: `@Immutable internal data class BackupChoiceUiModel(val alignConsequence: UiText, val overwriteConsequence: UiText)`. KDoc: what each option deletes, with the counts known for its side.
- [X] T020 [US2] In `SETTINGS/model/AccountBackupDialog.kt`, add `data class ChooseBackupSide(val choice: BackupChoiceUiModel, val selected: BackupSide = BackupSide.ALIGN_TO_CLOUD) : AccountBackupDialog` (depends on T018, T019).
  - KDoc: shown when both sides hold data; nothing is written until it is confirmed; dismissing it is "decide later".
  - Update the KDoc of `AccountChange`: its `operation` can now also be `RESTORE` or `BACK_UP`, for the copy that
    follows a sign-in.
- [X] T021 [US2] In `SETTINGS/model/AccountBackupUiEvent.kt`, add `data class SelectBackupSide(val side: BackupSide)` (KDoc: only selects, writes nothing) and `data object ConfirmBackupSide` (KDoc: runs the selected copy) (depends on T018).
- [X] T022 [P] [US2] Add to `STRINGS`, with the wording of contracts §6:
  - the choice: `account_backup_choice_title`, `account_backup_choice_message`, `account_backup_choice_align`,
    `account_backup_choice_align_description`, `account_backup_choice_align_consequence` (`%1$s`, `%2$s`, `%3$s`),
    `account_backup_choice_overwrite`, `account_backup_choice_overwrite_description`,
    `account_backup_choice_overwrite_consequence` (`%1$s`, `%2$s`, `%3$s`), `account_backup_choice_later`;
  - `<plurals name="account_backup_summary_platforms">` (one: `%1$d owned platform`, other: `%1$d owned platforms`);
  - the copy and its results: `account_backup_backing_up_title`, `account_backup_overwritten_message`,
    `account_backup_back_up_failed_message`.

  The wording must state plainly what each option deletes and where (FR-011).
- [X] T023 [US2] Add to `SETTINGS/mapper/AccountBackupUiMapper.kt` (depends on T019, T022):
  - `internal fun SignInBackupDecision.AskUser.toBackupChoiceUiModel(): BackupChoiceUiModel`:
    - `alignConsequence` = the align consequence string with three `PluralResource` arguments: the local games, lists
      and owned platforms.
    - `overwriteConsequence` = the overwrite consequence string with the cloud games and lists `PluralResource`s and
      `DateUtils.formatDateTime(cloud.createdAt)`, as the card formats it.
    - No platform count for the cloud side: it is not known (FR-011).
  - `internal fun BackupInfo.toOverwrittenUiText(): UiText`: games and lists plurals.
  - `internal fun RepositoryError.toBackUpFailedUiText(): UiText`.
- [X] T024 [US2] Create `SETTINGS_TEST/mapper/AccountBackupUiMapperTest.kt` (JUnit4; KDoc header). The module has no mapper test yet. Cases (depends on T023):
  - `toBackupChoiceUiModel()`: the align consequence is `account_backup_choice_align_consequence` with the local
    games, lists and owned-platforms `PluralResource`s (resource, quantity, argument). The overwrite consequence carries
    the cloud games and lists plurals and `DateUtils.formatDateTime(cloud.createdAt)`, and no platform argument.
  - `toRestoredUiText()` and `toOverwrittenUiText()` carry the games then the lists plurals.
  - A quantity of 1 and a quantity of 0 are passed through unchanged.

### Dialog (`:feature:settings`)

- [X] T025 [P] [US2] Create `SETTINGS/components/BackupChoiceOption.kt`: `@Composable internal fun BackupChoiceOption(title: String, description: String, consequence: String, selected: Boolean, destructive: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier)`.
  - **Layout**: a `Row` with `Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)`,
    holding a Material `RadioButton(selected, onClick = null)` and a `Column` with the title, the description and the
    consequence.
  - **Consequence colour**: `MaterialTheme.colorScheme.error` when `destructive`, otherwise `onSurfaceVariant`.
  - **Tokens**: spacing from `MaterialTheme.spacing`, never a `dp` literal; typography from `MaterialTheme.typography`.
  - **Preview**: a `@QuestLogPreviews` private preview with one selected and one destructive option, in
    `QuestLogTheme`.
  - KDoc: a tap only selects; the dialog's confirm button runs the copy.
- [X] T026 [US2] In `SETTINGS/components/AccountBackupDialogs.kt` (depends on T020, T022, T025):
  - **Signature**: add `onSelectBackupSide: (BackupSide) -> Unit` to `AccountBackupDialogs` and update its KDoc.
  - **`ChooseBackupSide` branch**, using the content-slot `CustomAlertDialog`:
    - **Title and content**: `account_backup_choice_title`; content is a `Column` with spacing tokens holding the
      message, then the Align option (`destructive = false`), then the Overwrite option (`destructive = true`). Each
      consequence is `asString()` of the UiModel's `UiText`.
    - **Buttons**: `confirmButtonText` is the selected option's name (`account_backup_choice_align` or
      `account_backup_choice_overwrite`); `dismissButtonText` is `account_backup_choice_later`; `onDismiss` handles
      back and a tap outside too.
  - **`AccountChangeDialog`**: map `CloudOperation.BACK_UP` to `account_backup_backing_up_title`, above the `else`.
  - **Previews**: the choice with Align selected, the choice with Overwrite selected, and backing up.
- [X] T027 [US2] In `SETTINGS/AccountBackupScreen.kt`, add `is AccountBackupDialog.ChooseBackupSide -> onEvent(AccountBackupUiEvent.ConfirmBackupSide)` to the `onConfirm` `when`, and pass `onSelectBackupSide = { onEvent(AccountBackupUiEvent.SelectBackupSide(it)) }` (depends on T021, T026).

### ViewModel (`:feature:settings`)

- [X] T028 [US2] In `SETTINGS/AccountBackupViewModel.kt` (depends on T013, T020, T021, T023):
  - **`AskUser`**: replace the US1 placeholder with `_uiState.update { it.copy(dialog =
    AccountBackupDialog.ChooseBackupSide(decision.toBackupChoiceUiModel())) }`. The sign-in operation then ends, so
    `runningOperation` is null while the dialog is open.
  - **`SelectBackupSide(side)`**: if the dialog is a `ChooseBackupSide`, copy it with `selected = side`; otherwise
    ignore. No use case call.
  - **`ConfirmBackupSide`**: if the dialog is a `ChooseBackupSide` and no operation runs, read `selected` and:
    - `ALIGN_TO_CLOUD` → `launchOperation(CloudOperation.RESTORE, AccountChange(RESTORE)) { restoreAfterSignIn() }`,
      reusing T013's function and its texts.
    - `OVERWRITE_CLOUD` → `launchOperation(CloudOperation.BACK_UP, AccountChange(BACK_UP)) { overwriteCloud() }`. The
      new `overwriteCloud()` calls `backUpUseCase()`; `Success` → `showBackup(data)` and `AccountChange(BACK_UP,
      data.toOverwrittenUiText())`; `Failure` → `AccountChange(BACK_UP, error.toBackUpFailedUiText())`.
    - No `ConfirmEmptyBackup` and no `ConfirmRestore`: the choice dialog is the confirmation (spec Assumptions).
  - **`DismissDialog`**: unchanged. It closes `ChooseBackupSide` ("decide later") because that is not an
    `AccountChange`.
  - Comment the "nothing is written before ConfirmBackupSide" rule where the dialog is set.
- [X] T029 [US2] Add to `SETTINGS_TEST/AccountBackupViewModelTest.kt` (depends on T028):
  - `AskUser` → the dialog is `ChooseBackupSide` with `selected == ALIGN_TO_CLOUD` and the expected `choice`;
    `runningOperation == null`; no restore or back-up call.
  - `SelectBackupSide(OVERWRITE_CLOUD)` → only `selected` changes, with no use case call; the same event with no
    choice dialog open is ignored.
  - `ConfirmBackupSide` with Align → `restoreBackupUseCase` once and no `ConfirmRestore`; the dialog runs
    `AccountChange(RESTORE)`, then shows the restored outcome; the card updates.
  - `ConfirmBackupSide` with Overwrite → `backUpUseCase` once and no `ConfirmEmptyBackup`; the dialog runs
    `AccountChange(BACK_UP)`, then shows `toOverwrittenUiText()`; the card updates.
  - Each copy's failure → its failure text, with the account still set.
  - `DismissDialog` on the choice → `dialog == null`; neither use case is called.
  - After that dismissal, the account flow emits the same account again (for example with one more provider) →
    the dialog stays closed and `decideSignInBackupUseCase` is not called again (FR-013).
  - `ConfirmBackupSide` while another operation runs → ignored.

**Checkpoint**: `./gradlew :core:data:testAndroidHostTest :feature:settings:testAndroidHostTest --console=plain -q`,
`./gradlew test`, `./gradlew :androidApp:assembleDebug`. Run quickstart §3 rows 5–9 on a device. Commit points:
- T016–T017: `fix(data): clear the paused automatic backup after a manual backup`;
- T018–T029: `feat(settings): ask which side to keep when signing in with local data`.

---

## Phase 6: User Story 4 — A failure never leaves me half-restored or signed out (Priority: P1)

**Goal**: every failed step after a sign-in keeps the user signed in, leaves the device unchanged, says what failed and
offers a Retry of that step. Close leaves the device unpaired, and the automatic backup stays paused
(FR-018 to FR-020; research R7).

**Independent Test**: quickstart §3 rows 10–14.

- [X] T030 [P] [US4] Add to `STRINGS`: `account_backup_check_failed_message` ("You are signed in, but your backup couldn't be checked. %1$s") and `account_backup_close` ("Close").
- [X] T031 [US4] Add `canRetry: Boolean = false` to `AccountBackupDialog.AccountChange` in `SETTINGS/model/AccountBackupDialog.kt`. KDoc: only meaningful once `outcome` is set; it marks a failed step after a sign-in, which Retry repeats.
- [X] T032 [US4] Add `data object RetrySignInFollowUp` to `SETTINGS/model/AccountBackupUiEvent.kt`. KDoc: repeats the failed step named by the dialog's `operation`, never the sign-in itself.
- [X] T033 [US4] Add `internal fun RepositoryError.toCheckFailedUiText(): UiText` (the check-failed string with `toUiText()` as `%1$s`) to `SETTINGS/mapper/AccountBackupUiMapper.kt` (depends on T030).
- [X] T034 [US4] In `SETTINGS/components/AccountBackupDialogs.kt` `AccountChangeDialog`, once `outcome != null`: with `canRetry`, confirm is `CoreUiRes.string.retry` and dismiss is `Res.string.account_backup_close`; otherwise "Got it", as today. Add a `RetryableFailureDialogPreview`. In `SETTINGS/AccountBackupScreen.kt`, the `AccountChange` branch of `onConfirm` sends `RetrySignInFollowUp` when `dialog.canRetry && dialog.outcome != null`, otherwise `DismissDialog` (depends on T030, T031, T032).
- [X] T035 [US4] In `SETTINGS/AccountBackupViewModel.kt` (depends on T028, T031, T032, T033):
  - **Retryable failures**:
    - The check failure in `followUpSignIn()` → `AccountChange(SIGN_IN, error.toCheckFailedUiText(), canRetry =
      true)`.
    - The failures in `restoreAfterSignIn()` and `overwriteCloud()` set `canRetry = true`.
    - **Except `RepositoryError.NotSignedIn`**, in all three places: `canRetry = false`, so the dialog shows only
      "Close". Only a new sign-in fixes an expired session, so a retry would fail forever. The dialog also outlives the
      account going null (see `onAccountChanged`), so it would otherwise offer Retry on a signed-out screen. Put the
      rule in one private helper, e.g. `RepositoryError.isRetryable()`, with a comment saying why.
  - **`RetrySignInFollowUp`**: proceed only if the dialog is an `AccountChange` with `canRetry` and a non-null
    `outcome`, and no operation runs. Then:
    - `SIGN_IN` → `launchOperation(SIGN_IN, AccountChange(SIGN_IN)) { followUpSignIn() }`.
    - `RESTORE` → `launchOperation(RESTORE, AccountChange(RESTORE)) { restoreAfterSignIn() }`.
    - `BACK_UP` → `launchOperation(BACK_UP, AccountChange(BACK_UP)) { overwriteCloud() }`.
    - Never `signInUseCase`.
  - **`DismissDialog`** on a finished retryable dialog closes it ("Close") and calls nothing; the existing guard for a
    running `AccountChange` stays.
- [X] T036 [US4] Add to `SETTINGS_TEST/AccountBackupViewModelTest.kt` (depends on T035):
  - **Failure states**:
    - Decision `Failure(NoNetwork)` → `AccountChange(SIGN_IN, toCheckFailedUiText(), canRetry = true)`, with the
      account still set and no restore or back-up call.
    - Restore and back-up failures carry `canRetry = true`.
    - `NotSignedIn` at each of the three steps (check, restore, back-up) → `canRetry == false`. A
      `RetrySignInFollowUp` on that dialog is ignored, with no further use case call.
    - The session ends while `ChooseBackupSide` is open (the account flow emits `null`) → `dialog == null`, and neither
      `restoreBackupUseCase` nor `backUpUseCase` is called.
  - **Retry**:
    - After a check failure → `decideSignInBackupUseCase` is called a second time and `signInUseCase` only once.
    - After a restore failure → `restoreBackupUseCase` is called again, and the decision is not re-read.
    - After a back-up failure → `backUpUseCase` is called again.
    - A retry that succeeds ends in the success outcome with `canRetry == false`.
  - **Close and guards**:
    - `DismissDialog` after a failure → `dialog == null` and no further call.
    - `RetrySignInFollowUp` with no retryable dialog, or while an operation runs → ignored.

**Checkpoint**: `./gradlew :feature:settings:testAndroidHostTest --console=plain -q`, `./gradlew test`,
`./gradlew :androidApp:assembleDebug`. Run quickstart §3 rows 10–14 on a device. Commit point
(e.g. `feat(settings): offer a retry when the sign-in restore or backup fails`).

---

## Phase 7: Polish & Cross-Cutting Concerns

- [X] T037 [P] In `core/data/CLAUDE.md`, section "Backup", add two short rules:
  - `compareWithCloud()` reads only, and reads under `operationLock` so the sign-in decision never mixes states.
  - `AutoBackupCoordinator` also checks when the device's backup record changes, so a manual back-up or restore clears
    **Paused** at once. Extend the coordinator sentence that lists its triggers.
- [X] T038 [P] In `feature/CLAUDE.md`, "Dialogs" bullet: the `AccountBackupDialog.AccountChange` example now also covers the restore or back-up that follows a sign-in, with a Retry when it fails.
- [X] T039 [P] In `docs/backlog.md`, delete the whole "Restore the backup automatically on sign-in" entry (instructions, not a changelog: delete, do not annotate).
- [X] T040 Run the full verification and fix anything red: `./gradlew test`, `./gradlew :shared:desktopTest --console=plain -q`, `./gradlew :androidApp:assembleDebug`. Report each command's result.
- [ ] T041 Run quickstart §3 rows 1–16 on Android, in the order the quickstart gives (row 9 last), and record each row's result in `specs/025-signin-restore-choice/quickstart.md`: a short "Results" table under §3, with the date. Record two items the code cannot prove:
  - **SC-007**: row 1's timing note.
  - **SC-006**: the walkthrough with at least 5 people. Record it as **not run** unless the owner runs it; it is an
    outcome measure, not a build task.
- [ ] T042 On a Mac: `./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 -q` and the `xcodebuild` command from quickstart §2, then the iOS rows that can run. Sign in with Apple cannot run in the Simulator (`docs/tech-debt.md`). Record every iOS row, and the desktop rows, as run or **not run**, never assumed.

---

## Dependencies & Execution Order

### Phase dependencies

- **Foundational (Phase 2)** blocks everything.
- **US1 (Phase 3)** needs Phase 2. It is the MVP.
- **US3 (Phase 4)** needs T014 (the test fixture). It is tests only.
- **US2 (Phase 5)** needs T013 for the ViewModel tasks. T016–T017 (coordinator) need only Phase 2 and can run in
  parallel with US1.
- **US4 (Phase 6)** needs T028, because retry covers the copies US2 adds.
- **Polish (Phase 7)** comes last.

### Within a story

Model and strings, then mappers, then composables, then ViewModel, then tests. The ViewModel tests close each story.

### Parallel opportunities

- **Phase 2**: T001 first; then T002 and T003 in parallel. After T004, T005 and T006 can run side by side (different
  files). T009 follows T008.
- **US1**: T010 in parallel with the Phase 2 tail.
- **US2**:
  - T016–T017 in parallel with the whole UI track.
  - T024 follows T023.
  - T018, T019, T022 and T025 in parallel, all different files.
  - T026 waits for T020, T022 and T025.
- **US4**: T030 in parallel with T031 and T032.
- **Polish**: T037, T038 and T039 in parallel.

### Parallel example: User Story 2

```text
Together: T016 (AutoBackupCoordinator.kt) · T018 (BackupSide.kt) · T019 (BackupChoiceUiModel.kt)
          · T022 (strings.xml) · T025 (BackupChoiceOption.kt)
Then:     T020, T021 → T023 → T026 → T027 → T028 → T029;   T017 after T016
```

## Implementation Strategy

1. **MVP (Phase 2 + US1)**: an empty device restores on sign-in, which is the case that hurts most often.
   - A device with data still behaves as today: it is not asked, nothing is written, and the automatic backup stays
     paused.
   - This is safe to ship on its own.
2. **+ US3**: proves the quiet cases.
3. **+ US2**: the choice. The coordinator fix (T016) can ship before it on its own, since it also fixes spec 024's
   "Back up now" from the paused state.
4. **+ US4**: retries. Before it, a failure already leaves both sides untouched, but the user has to start again from
   the manual actions.
5. **Polish**: the docs, the backlog and the device runs.

Every checkpoint leaves Android building and `./gradlew test` green, and is a point to stop, summarise and propose the
commit to the owner.
