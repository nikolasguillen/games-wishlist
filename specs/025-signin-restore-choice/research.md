# Research: Restore on Sign-in, with a Choice When the Device Has Data

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md) | **Date**: 2026-12-18

The spec left no `[NEEDS CLARIFICATION]`. These are the design questions planning had to settle against the code
as it is on `025-signin-restore-choice` (after spec 024 shipped with automatic backup on).

## What exists today

- `AccountBackupViewModel.signIn()` runs `SignInUseCase` inside `launchOperation(SIGN_IN)` and ends in
  `AccountBackupDialog.AccountChange(SIGN_IN, "You are signed in.")`. Nothing looks at the backup.
- `onAccountChanged` reads `GetBackupInfoUseCase` for the backup card whenever a new account id appears.
- The manual **Restore** asks `ConfirmRestore` when `HasLocalUserDataUseCase()` is true and restores straight away
  otherwise; the manual **Back up** asks `ConfirmEmptyBackup` only when the device is empty. Both report through a
  `ShowMessage` snackbar.
- `BackupRepositoryImpl` holds one `operationLock`. `restore()` is all-or-nothing and hands its record to
  `UserDataDao.replaceUserData`, which writes it and makes the account the only paired one in the same transaction.
  `backUp()` writes every part, then the manifest, then `recordBackup` (record + pairing).
- `BackupSyncDao.isPaired(uid)` answers "has this device been brought together with this account".
- `UserDataDao.hasUserData()` is the single "no data" rule; `readUserDataFingerprintRows()` is a light read of the
  lists, memberships, owned platform ids and saved games (same predicate as the backup's games).
- `OnboardingViewModel.restoreFromBackup()` (spec 023) reads the backup info and restores with no question. It is out
  of scope and stays as it is.

## R1 — Where the decision lives

**Decision**: a domain use case, `DecideSignInBackupUseCase`, returns a `SignInBackupDecision`
(`NothingToDo`, `RestoreWithoutAsking`, `AskUser`) from the facts a new read-only repository member,
`BackupRepository.compareWithCloud()`, gathers. The ViewModel runs the decision with the **existing**
`RestoreBackupUseCase` and `BackUpUseCase`.

**Rationale**: the order of precedence (no backup → paired → empty → ask) is a business rule; in the domain it gets
its own JVM test without a ViewModel or a repository fake. Running each copy through the existing use cases is what
FR-017 asks: there is no new write path, and each step can be shown and retried on its own.

**Alternatives considered**:
- *All in the ViewModel*, like `OnboardingViewModel`: it would need three use cases for the facts and would bury the
  precedence in UI code that only a ViewModel test reaches.
- *A repository method that decides and restores*: it would put a product rule in the data layer and make a second
  restore entry point, which FR-017 forbids.

## R2 — Reading the facts consistently

**Decision**: `compareWithCloud()` reads, under `operationLock`, the signed-in uid, the cloud manifest, `isPaired(uid)`,
`hasUserData()` and the local counts, and returns them as one `BackupComparison`. It touches the network, so it returns
`AppResult` (constitution II).

**Rationale**: under the lock no backup, restore or automatic backup can land between two of the reads, so the
decision never mixes a manifest from before an upload with a pairing from after it. The extra cost is one manifest
read, which `backUp()` already does first for the same reason (offline fails at once).

**Alternatives considered**: separate use cases for each fact. Check-then-act across the lock; rejected for the same
reason spec 024 kept `backUpAutomatically()`'s checks in the repository.

## R3 — Counting what each side would lose

**Decision**:
- **Device side**: `readUserDataFingerprintRows()` → `savedGames.size`, `lists.size`, `ownedPlatformIds.size`.
- **Cloud side**: the manifest's `gameCount` and `listCount` (already in `BackupInfo`), plus its `createdAt`.
- **"No data"** stays `hasUserData()`, not derived from the counts.

**Rationale**: the light read already exists and uses the same saved-game predicate as the backup's `gameCount`, so
"12 games here" and "40 games in the backup" count the same thing. No DAO, entity or schema change. Keeping
`hasUserData()` as the only rule means the tech-debt fix for a customised default list will change one query, not two.

**Alternatives considered**:
- Three new `COUNT(*)` queries: more SQL for the same numbers.
- Deriving "no data" from the counts (`games > 0 || lists > 1 || platforms > 0`): today it is equivalent, but it is a
  second copy of a rule that is expected to change.

The cloud's owned-platform count is not in the manifest. The spec says to leave out a number that is not known; the
backup format is out of scope.

## R4 — Order of precedence

**Decision**: `NothingToDo` when there is no manifest, or when the device is paired with the account; otherwise
`RestoreWithoutAsking` when `hasUserData()` is false; otherwise `AskUser`.

**Rationale**: exactly the spec's edge-case order. A paired device that is now empty is not restored (FR-004); the
manual Restore remains.

## R5 — The choice dialog

**Decision**: one `CustomAlertDialog` (the content-slot overload):
- **Content**: a short explanation, then two selectable options. Each option shows its name, one line on what it does,
  and its consequence with counts. Option 1 is **Align to cloud**; option 2 is **Overwrite cloud**, whose consequence is
  drawn in the error colour.
- **Selection**: Align to cloud is preselected. A tap on an option only selects it.
- **Buttons**: the confirm button is labelled with the selected option's action ("Align to cloud" or "Overwrite
  cloud"). The dismiss button is "Decide later". Back and a tap outside also mean "decide later".
- **No second confirmation** after the dialog (spec Assumptions).

**Rationale**: "cannot be answered by accident" (FR-010, FR-012) means at least one deliberate tap on a button that
names the action. Selecting first and confirming second, with the button naming what it does, is that. Preselecting
Align to cloud is the spec's "first and default". A single tap anywhere in the content never runs a copy.

**Alternatives considered**:
- *Two action buttons inside the content*: one tap destroys a side; the dialog's own confirm button would be empty;
  easier to hit by accident.
- *No preselection, confirm hidden until a pick*: safer still, but contradicts "default option". It can be adopted
  later with no change outside the dialog.

**Why only Overwrite cloud is drawn in the error colour** (FR-010), although both options delete something:
- **Overwrite cloud** deletes the one copy that other devices and a reinstall depend on.
- **Align to cloud** deletes only what is on this device, and its consequence still names it, with the counts
  ("Deletes from this device: …").
- **Colouring both** would make the two options look equally dangerous, and the default would lose the emphasis
  FR-010 asks for.

There is no radio component in `:core:ui`; a small `BackupChoiceOption` composable is added to
`feature/settings/components/` (it is used by this dialog only, so it stays in the feature).

## R6 — Progress and result

**Decision**: the existing `AccountBackupDialog.AccountChange` carries the whole flow, from the sign-in tap to the
result:
- **Titles**: it gains titles for `RESTORE` ("Restoring your backup") and `BACK_UP` ("Backing up"); `SIGN_IN` keeps
  "Signing in", including while the backup is being checked.
- **Retry**: it gains `canRetry: Boolean`. A failure shows the error with **Retry** as the confirm button and
  **Close** as the dismiss button. A success shows the result with **Got it**, as today.
- **Choice dialog**: closing it ends the sign-in operation. Confirming it starts a new `RESTORE` or `BACK_UP`
  operation shown in the same `AccountChange` dialog.

**Rationale**:
- The sign-in result is already reported in this dialog, so the restore's result (with counts) belongs there too:
  one dialog from tap to outcome.
- A retry needs a button; a snackbar's action is easy to miss and times out.
- The backup card still updates through `showBackup(info)`, as for the manual actions (FR-015).

**Alternatives considered**: snackbar results like the manual actions. Rejected because the sign-in result is already
a dialog, and FR-018 asks for a retry the user can find.

## R7 — Retry semantics

**Decision**: the failed step is the `AccountChange` dialog's `operation`; retrying never repeats the sign-in.

| Failed step | Dialog | Retry does |
|---|---|---|
| Checking the backup | `AccountChange(SIGN_IN, error, canRetry = true)` | the whole decision again (the facts may have changed) |
| Automatic restore or Align to cloud | `AccountChange(RESTORE, error, canRetry = true)` | the restore again |
| Overwrite cloud | `AccountChange(BACK_UP, error, canRetry = true)` | the back-up again |

**Close** leaves the device unpaired; the automatic backup stays paused as today (FR-020).

**`NotSignedIn` is never retryable**:
- **Retrying cannot work.** An expired session is fixed only by a new sign-in, so a retry would fail forever.
- **The screen would contradict itself.** `onAccountChanged` keeps an `AccountChange` dialog open after the account
  goes null, so the reported result survives a sign-out. A Retry left on that dialog would sit over a signed-out
  screen.

That failure therefore shows only **Close**. The open choice dialog is different: it is not an `AccountChange`, so it
closes when the account goes null, and the sign-in button explains the rest.

**Rationale**: the dialog is modal, so the device's data cannot change between a failed copy and its retry. Running
the decision again would re-ask a choice the user already made. A failed check has nothing to keep, so it starts over.

## R8 — The automatic backup leaving "paused" after Overwrite cloud

**Finding**: after a successful **restore**, the user tables are rewritten, the invalidation flow fires,
`AutoBackupCoordinator` finds nothing pending and shows **Up to date**. After a successful **manual back-up** nothing
the coordinator watches changes: only `backup_sync_record` and `backup_paired_accounts` are written, and the
invalidation flow ignores them on purpose. The status stays **Paused: this account already has a backup** until the
user's next change. The pairing itself is correct, so the next change is backed up, but the screen says otherwise.
This also affects spec 024's manual "Back up now" from the paused state; spec 024 did not list it.

**Decision**: `AutoBackupCoordinator.runWhileActive()` also treats a change of `BackupRepository.observeLastBackup()`
as a trigger. A new record leads to `checkPending()`, which finds the fingerprint equal and sets **Up to date**.

**Rationale**:
- One extra collector, using a flow the coordinator already reads.
- It follows the coordinator's own model: every status comes from a check.
- It cannot loop. The coordinator's own backup writes a record too, but that trigger only finds nothing pending.

**Alternatives considered**:
- Have the ViewModel hide the paused status after a back-up: the screen would disagree with the coordinator.
- Watch the bookkeeping tables in the invalidation flow: `UserDataDao` documents that it must not, so that recording
  a backup can never start another one.

This changes `:core:data` outside the feature's own files; the plan calls it out.

## R9 — Leaving the screen, killing the app

**Decision**: no change. The follow-up runs in `viewModelScope` inside `launchOperation`, like every cloud action on
this screen, and the `AccountChange` dialog cannot be dismissed while it runs.

**Rationale**:
- A cancelled restore rolls back with its transaction, and its imported covers are deleted.
- A cancelled back-up leaves the previous manifest in place.
- So leaving or killing the app never half-applies a copy (spec edge cases). A choice dialog that is lost to process
  death is the same as "Decide later".

**Alternatives considered**: the application scope. It would let a copy outlive the screen that shows its result, for
no gain.

## R10 — Texts

**Decision**:
- All new text goes in `feature/settings/.../strings.xml` (English is the only language the app ships).
- Counts reuse the existing `account_backup_summary_games` and `account_backup_summary_lists` plurals. One new plural
  is added for owned platforms.
- The plurals are nested as `UiText.PluralResource` arguments inside a `UiText.StringResource`; `UiText` resolves
  nested arguments.
- The backup's date uses `DateUtils.formatDateTime`, as on the card.
- Errors go through `RepositoryError.toUiText()`, inside a sentence that says what failed and that nothing was
  changed.

## R11 — Scope boundaries in code

- **Only `AccountBackupUiEvent.SignIn` triggers the follow-up.** Account deletion's re-authentication
  (`DeleteAccountUseCase`) and the welcome flow (`OnboardingViewModel`) do not go through `signIn()`. Linking a second
  method is not offered on this screen today; if it is added, it must not call the follow-up (FR-002).
- **The card read in `onAccountChanged` stays.** It runs in parallel and is replaced by the result of a restore or
  back-up. No attempt is made to share its manifest read with `compareWithCloud()`: it is one small document, and
  keeping them separate leaves the card's loading and retry behaviour untouched.

## R12 — Rejected: checking the backup's format version before asking

A newer-version backup could be detected in `compareWithCloud()`, so the dialog would offer only "Overwrite cloud".
This was rejected:
- **Restore already refuses it** with `BackupFromNewerVersion`, and the device is left untouched (FR-019).
- **It is rare.** The only way to get one is to restore on a device that runs an older app.
- **It would mean a domain change.** The flag would have to be carried through `BackupInfo`.
