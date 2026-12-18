# Implementation Plan: Restore on Sign-in, with a Choice When the Device Has Data

**Branch**: `025-signin-restore-choice` | **Date**: 2026-12-18 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/025-signin-restore-choice/spec.md`

## Summary

When a sign-in from Settings → Account & backup succeeds, the app checks the account's backup against the device and:
- **does nothing** when the account has no backup, or the device is already paired with it;
- **restores without asking** when the device holds no user data, and says what came back;
- **asks** "Align to cloud" (restore; first and preselected) or "Overwrite cloud" (back up) when both sides hold data,
  with the counts each would lose, or lets the user decide later.

Technically:
- **A read-only `BackupRepository.compareWithCloud()`** gathers the facts under the existing `operationLock`: the
  manifest, the pairing, `hasUserData()`, and the device's counts from the existing light read (R2, R3). It needs no
  schema change.
- **A domain `DecideSignInBackupUseCase`** applies the order of precedence (R1, R4) and is unit-tested on its own.
- **`AccountBackupViewModel` runs the decision with the existing `RestoreBackupUseCase` and `BackUpUseCase`**, so
  there is no new write path (FR-017). Progress, results and retries stay in the existing `AccountChange` dialog
  (R6, R7). A new `ChooseBackupSide` dialog holds the choice (R5).
- **`AutoBackupCoordinator` gains one trigger**: a new backup record, so "Overwrite cloud" (and spec 024's manual
  "Back up now") clears the **Paused** status at once instead of at the next change (R8).

## Technical Context

**Language/Version**: Kotlin 2.4.20 (JVM toolchain 21, Java 11 bytecode). No Swift change.

**Primary Dependencies**: existing ones only: Compose Multiplatform 1.12.1, Koin 4.2.2, Room 2.8.5, kotlinx-coroutines.
No new library and no plugin change.

**Storage**: none changed. No Room entity, DAO query, DataStore key, backup format or Firestore rule changes. The
feature reads `UserDataDao.hasUserData()`, `UserDataDao.readUserDataFingerprintRows()`, `BackupSyncDao.isPaired()` and
the cloud manifest. It writes only through the existing `restore()` and `backUp()`.

**Testing**: JUnit4 + MockK + kotlinx-coroutines-test, in `androidHostTest`:
- `:core:domain`: `DecideSignInBackupUseCaseTest` (new).
- `:core:data`: `BackupRepositoryImplTest` (extended, with its existing `FakeCloudAuth`, `FakeCloudBackupStore`,
  `FakeBackupSyncDao` and mocked `UserDataDao`) and `AutoBackupCoordinatorTest` (extended, with `FakeBackupRepository`).
- `:feature:settings`: `AccountBackupViewModelTest` (extended; the existing 48 tests keep passing with one more mocked
  use case).
- `:shared`: `KoinGraphTest` and `DesktopKoinGraphTest`.

**Target Platform**: Android (minSdk 29, compile/targetSdk 37), iOS 16+ and desktop (JVM). Everything is in
`commonMain`.

**Project Type**: Kotlin Multiplatform app. No new module, route, screen or repository.

**Performance Goals**: SC-007, an automatic restore after sign-in takes as long as a manual one. The added cost is one
manifest read and one light local read, under the lock, before the restore.

**Constraints**:
- Nothing is written before an explicit confirmation when the device has data.
- One cloud operation at a time.
- No half-applied copy.
- No text outside resources.
- No `android.*` or `java.*` in `commonMain`.
- The welcome flow (spec 023) is untouched.

**Scale/Scope**: about 7 new Kotlin files (one type per file), 2 new test files and about 14 changed files, plus about 18 strings.

No unknowns remain: [research.md](research.md) R1–R12 settle every open point.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-checked after Phase 1 design. Both pass.*

| Principle | Check | Result |
|-----------|-------|--------|
| **I. Module boundaries** | No new module or edge. `:feature:settings` reaches the feature only through `:core:domain` (one new use case) and `:core:model` (three new plain types). `:core:data` already implements `BackupRepository` over `:core:database` and `:core:cloud`. No navigation change. | ✅ |
| **II. Typed errors** | `compareWithCloud()` touches the network, so it returns `AppResult<BackupComparison>`, built with the factories. Errors go through `toRepositoryError()`, and `CancellationException` is rethrown. Error text uses `RepositoryError.toUiText()`. No new `RepositoryError`. | ✅ |
| **III. UI renders** | The ViewModel decides which dialog shows, what each step does, and the `UiText` of every consequence and result. `AccountBackupDialogs` and `BackupChoiceOption` render state and emit `SelectBackupSide`, `ConfirmBackupSide`, `RetrySignInFollowUp` and `DismissDialog`. The dialog is ViewModel-owned `dialog` state, per `feature/CLAUDE.md`. | ✅ |
| **IV. Reuse first** | Reused: `CustomAlertDialog` (content slot), `AccountChange`, `launchOperation`, `showBackup`, the summary plurals, `DateUtils.formatDateTime`, `CoreUiRes.string.retry`, `MaterialTheme.spacing`, `RestoreBackupUseCase` and `BackUpUseCase`. **No new repository.** One new composable, `BackupChoiceOption`: `:core:ui` has no selectable option row (R5). | ✅ |
| **V. Local verification** | The four host-test suites, `./gradlew test`, `:shared:desktopTest` and `:androidApp:assembleDebug`. The iOS link and `xcodebuild` run on the Mac. Quickstart §3 on a device. No CI or lint assumed. | ✅ |
| **Persistence** | No entity change; the schema and `version = 1` are untouched. | ✅ |
| **Injection** | `factoryOf(::DecideSignInBackupUseCase)` in `domainModule`. The ViewModel stays `viewModelOf`, with one more constructor parameter. No `SavedStateHandle`. Both graph tests cover it. | ✅ |
| **KMP** | Everything is in `commonMain`. No platform capability, so `platform-contracts.md` is unchanged. | ✅ |
| **Known deviations** | The "seeded default list counts as no data" entry in `docs/tech-debt.md` is inherited, not fixed (out of scope per the spec). | ✅ |

**Post-design re-check**: the contracts and data model add nothing beyond the rows above. The `AutoBackupCoordinator`
change (R8) touches spec 024's code to make this feature's FR-014 visible. It is listed under Complexity Tracking.

## Project Structure

### Documentation (this feature)

```text
specs/025-signin-restore-choice/
├── plan.md                               # this file
├── research.md                           # R1–R12
├── data-model.md
├── quickstart.md
├── contracts/signin-backup-contracts.md
├── checklists/requirements.md
└── tasks.md                              # /speckit-tasks, not created here
```

### Source Code (repository root)

```text
core/model/src/commonMain/.../core/model/
  + LocalDataSummary.kt, BackupComparison.kt, SignInBackupDecision.kt (sealed, cases in file)

core/domain/src/commonMain/.../core/domain/
  repository/BackupRepository.kt                 + compareWithCloud()
  usecase/backup/  + DecideSignInBackupUseCase.kt
  di/DomainKoin.kt                               + factoryOf(::DecideSignInBackupUseCase)
core/domain/src/androidHostTest/.../usecase/backup/
  + DecideSignInBackupUseCaseTest.kt

core/data/src/commonMain/.../core/data/
  repository/BackupRepositoryImpl.kt             + compareWithCloud()
  backup/AutoBackupCoordinator.kt                + observeLastBackup() as a trigger in runWhileActive()
core/data/src/androidHostTest/.../core/data/
  repository/BackupRepositoryImplTest.kt         extended
  backup/AutoBackupCoordinatorTest.kt            extended
  backup/FakeBackupRepository.kt                 + compareWithCloud() (its lastBackup flow is already settable)

feature/settings/src/commonMain/.../feature/settings/
  AccountBackupViewModel.kt                      + decide-and-follow-up after sign-in, choice, retry
  AccountBackupScreen.kt                         passes the new events to the dialogs
  components/AccountBackupDialogs.kt             + ChooseBackupSide; AccountChange titles and Retry/Close
  components/BackupChoiceOption.kt               new (selectable option row)
  mapper/AccountBackupUiMapper.kt                + AskUser → BackupChoiceUiModel; result and failure UiTexts
  model/  AccountBackupDialog.kt (+ ChooseBackupSide; AccountChange.canRetry), AccountBackupUiEvent.kt
          (+ SelectBackupSide, ConfirmBackupSide, RetrySignInFollowUp), BackupSide.kt (new),
          BackupChoiceUiModel.kt (new)
  composeResources/values/strings.xml            + about 18 strings (contracts §6)
feature/settings/src/androidHostTest/.../
  AccountBackupViewModelTest.kt                  extended
  mapper/AccountBackupUiMapperTest.kt            new (the module's first mapper test)

docs and instructions
  core/data/CLAUDE.md                            Backup: compareWithCloud is read-only under the lock; the
                                                 coordinator also checks when a backup record is written
  feature/CLAUDE.md                              the Dialogs bullet: AccountChange now also reports the
                                                 sign-in's restore or back-up, with a retry
  docs/backlog.md                                remove "Restore the backup automatically on sign-in" once shipped
```

**Structure Decision**: the existing layered multi-module layout. Each piece lands where the cloud backup already lives:
- `:core:model`: the facts and the decision.
- `:core:domain`: the rule.
- `:core:data`: the read and the status trigger.
- `:feature:settings`: the dialogs.

## Implementation order

`tasks.md` replaces this layer-by-layer order with a story-by-story one (US1 → US3 → US2 → US4), so each checkpoint
is a working increment. The steps below still describe what each layer needs.

Each step leaves Android building and `./gradlew test` green. No step exposes half a feature: the sign-in follow-up
is wired in only at step 4.

1. **Model and domain**: the three `:core:model` types; `BackupRepository.compareWithCloud()`, with
   `BackupRepositoryImpl`'s real implementation and the `FakeBackupRepository` member; `DecideSignInBackupUseCase`
   and its Koin line. Tests: `DecideSignInBackupUseCaseTest` and the `compareWithCloud` cases of
   `BackupRepositoryImplTest`.
2. **Status after a manual back-up**: the coordinator trigger (R8), with its test. Visible effect: "Back up now" from
   the paused state shows **Up to date** at once.
3. **Dialogs and strings**: `BackupSide`, `BackupChoiceUiModel`, `ChooseBackupSide`, `AccountChange.canRetry`, the new
   events (handled as no-ops), `BackupChoiceOption`, the dialog rendering, the mapper and the strings, with previews.
   Nothing opens them yet.
4. **ViewModel**: the follow-up after sign-in, the choice, the retry and decide-later, with the
   `AccountBackupViewModelTest` cases. The feature is live from here.
5. **Docs and rules**: `core/data/CLAUDE.md`, `feature/CLAUDE.md`, and the backlog entry.
6. **Validation**: quickstart §3 on Android, then iOS and desktop, with the results recorded.

## Test cases

### `DecideSignInBackupUseCaseTest` (new; mocked `BackupRepository`)
- No backup → `NothingToDo`, whatever the device holds and whatever the pairing.
- Backup, paired → `NothingToDo`, with data and without.
- Backup, unpaired, no user data → `RestoreWithoutAsking(cloud)`.
- Backup, unpaired, user data → `AskUser(local, cloud)`, with the counts passed through.
- `Failure(NoNetwork)` → the same failure.

### `BackupRepositoryImplTest` (extended)
- **Signed out** → `NotSignedIn`, with no store call.
- **Offline** → `NoNetwork`. The manifest is read before anything local, so neither the pairing nor the user data is
  read.
- **No manifest** → `cloud == null`.
- **Manifest** → `cloud` carries the manifest's time and counts.
- **Pairing**: `pairedWithAccount` follows `FakeBackupSyncDao` for the signed-in uid only; another uid's pairing does
  not count.
- **Local side**: `local` counts the fingerprint rows' saved games, lists and owned platforms, and `hasUserData`
  follows the DAO.
- **No writes**: no part, manifest, record or pairing is written, and `replaceUserData` is never called.
- **Lock**: a `compareWithCloud()` started during a back-up sees the back-up's result: the manifest is present and the
  device is paired.

### `AutoBackupCoordinatorTest` (extended)
- Active and **Paused (account has another backup)**; the fake's last backup changes, as a manual back-up's record
  would → the status becomes **Up to date** with no `backUpAutomatically()` call.
- Active and **Up to date**; the coordinator's own back-up writes a record → exactly one attempt in total, with no
  follow-up upload.

### `AccountBackupUiMapperTest` (new)
- The choice's consequence texts carry the right resources, quantities and date, and no cloud platform count.
- The restored and overwritten results carry the games then the lists plurals.

### `AccountBackupViewModelTest` (extended; the use cases mocked)
- **Sign-in leads to the decision**:
  - `NothingToDo` → `AccountChange(SIGN_IN, signed-in message)`; no restore or back-up call.
  - `RestoreWithoutAsking` → `RestoreBackupUseCase` called once, with no confirmation dialog in between.
  - The restore's success → `AccountChange(RESTORE, restored message with the counts)`, and the card shows the
    restored info.
  - `AskUser` → `ChooseBackupSide` with Align to cloud selected, consequence texts carrying both sides' counts and the
    date, and no restore or back-up call. `runningOperation` is null while it is open.
- **The choice dialog**:
  - `SelectBackupSide(OVERWRITE_CLOUD)` → only the selection changes; no use case call.
  - `ConfirmBackupSide` with Align → `RestoreBackupUseCase`; with Overwrite → `BackUpUseCase`. Each shows its
    `AccountChange` running, then its result, and updates the card.
  - `DismissDialog` on the choice → `dialog == null`; no restore or back-up call.
- **Failures and retry**:
  - A failure at check, restore or back-up → `AccountChange(op, failure text, canRetry = true)`. The account stays
    set.
  - `RetrySignInFollowUp` after a check failure → the use case is called again; `SignInUseCase` is not.
  - After a restore failure → restore again. After a back-up failure → back up again.
  - Close (`DismissDialog`) → nothing called.
- **Guards**:
  - `SignInCancelled` and sign-in failures behave as today.
  - `ConfirmBackupSide` and `RetrySignInFollowUp` while an operation runs → ignored.
  - `DismissDialog` while an `AccountChange` runs → ignored, as today.

## Decisions for the owner

Settled: the spec now states decisions 1 and 2 (FR-012, FR-015) after `/speckit-analyze` on 2026-12-18. Decision
3 stands as planned.

1. **Choice dialog interaction** (R5): two selectable options with Align to cloud preselected and a confirm button
   that names the selected action, versus two direct action buttons, or no preselection. Recommended and planned:
   preselected plus a named confirm. It is easy to change later: only `AccountBackupDialogs` and `BackupChoiceOption`
   are affected.
2. **Results in the sign-in dialog, not a snackbar** (R6), unlike the manual actions. This keeps one dialog from the
   tap to the outcome and gives failures a Retry.
3. **The coordinator trigger** (R8) also changes spec 024's manual "Back up now" from the paused state: the status
   clears at once, where today it clears on the next change. That fixes a gap spec 024 did not list.

## Follow-ups (not in this feature)

- **A newer-version backup**: detect it before asking and offer only "Overwrite cloud" (R12).
- **The seeded default list**: counting a renamed or customised default list as data (`docs/tech-debt.md`) would
  change `hasUserData()` and so this feature's "no data" case with it.

## Complexity Tracking

No constitution violation. Listed for visibility only:

| Item | Why needed | Simpler alternative rejected because |
|---|---|---|
| `BackupRepository` gains `compareWithCloud()` | The facts behind the decision must be read under the same lock as backing up and restoring (R2) | Separate use cases for the manifest, the pairing and the local data would be check-then-act across the lock |
| `AutoBackupCoordinator` gains a trigger on the backup record (spec 024 code) | After "Overwrite cloud" the status must stop saying **Paused** (FR-014, SC-003) | A ViewModel-side override would disagree with the coordinator; watching the bookkeeping tables in the invalidation flow is ruled out by `UserDataDao`'s contract |
| A new composable, `BackupChoiceOption` | The choice needs selectable rows with a consequence line; `:core:ui` has none | Two plain buttons make a destructive copy one tap away (R5) |
