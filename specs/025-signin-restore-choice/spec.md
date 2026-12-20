# Feature Specification: Restore on Sign-in, with a Choice When the Device Has Data

**Feature Branch**: `025-signin-restore-choice`

**Created**: 2026-12-18

**Status**: Draft

**Input**: User description: "Restore the cloud backup automatically when the user signs in from Settings → Account &
backup. Today signing in only reports 'signed in'. Since the automatic backup is now on, a device that holds its own
data and signs in to an account that already has a backup is left with the automatic backup paused ('account has
another backup') until the user finds the manual restore. When the device has no user data, restore without asking and
show what came back. When it has data, ask the user to choose between two one-way copies, 'Align to cloud' (restore,
discard local data; first and default) and 'Overwrite cloud' (back up local data, discard the cloud backup), stating
what each option destroys with counts, and letting the user decide later. No backup in the cloud, or a device already
paired with the account: nothing happens. No merge; failures leave the local data untouched, keep the user signed in
and offer a retry; reuse the existing restore and back-up operations and their safety rules. The first-launch sign-in
page (spec 023) is out of scope."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Signing in on an empty device brings my data back (Priority: P1)

A user who has a backup in their account opens Settings → Account & backup on a device that holds nothing of theirs
(only the empty default wishlist, no saved game, no owned platform) and signs in. Without any further tap, the app
restores the account's backup, and the sign-in result tells them that their data was restored and how much came back
(how many games, in how many lists). Their lists and games are on the device when they leave Settings, and the
automatic backup is working, not paused.

**Why this priority**: This is the common case (a reinstall, a new phone where the user skipped the first-launch
sign-in) and the one the feature exists for: signing in should be enough to get the data back. It is also the case
with nothing to lose, so it can be done without asking.

**Independent Test**: With a backup of 30 games in 4 lists in the account, clear the app's data, skip the first-launch
sign-in, sign in from Settings, and confirm that, with no other tap, the result says 30 games in 4 lists were restored,
the lists are on the device, and the automatic backup status is not paused.

**Acceptance Scenarios**:

1. **Given** a device with no user data and an account that has a backup, **When** the user signs in from Account &
   backup, **Then** the backup is restored without a confirmation, and the result shown says that a restore happened
   and how many games and lists came back.
2. **Given** the same restore has succeeded, **When** the user looks at Account & backup, **Then** the backup card
   shows the restored backup as the manual restore does today, and the automatic backup is not paused.
3. **Given** the same restore has succeeded, **When** the user opens their lists, **Then** the restored lists, games
   and owned platforms are there.
4. **Given** the restore is running, **When** the user looks at the screen, **Then** they see that their backup is
   being restored, and no other cloud action can be started until it ends.

---

### User Story 2 - Signing in on a device that has its own data asks me which side to keep (Priority: P1)

A user who already keeps games on this device signs in to an account that also has a backup, made on another device
or earlier. The two do not agree, and only one can be kept. The app asks them, in one dialog, which copy wins:

- **Align to cloud** (first, and the default): the device takes the cloud backup; the games, lists and platforms on
  this device are discarded.
- **Overwrite cloud**: the cloud takes this device's data; the backup in the account is discarded.

Each option says in plain words what it destroys, with the numbers on each side (for example "The 12 games and 3 lists
on this device will be deleted" and "The backup of 40 games and 5 lists in your account will be deleted"). The user can
also close the dialog and decide later. Whatever they pick, the result is shown the way the manual Restore and Back up
already show it, and the automatic backup starts working.

**Why this priority**: This is the case that breaks today: the automatic backup silently pauses and nothing tells the
user why their changes are not saved. Getting it wrong destroys data, so the choice must be explicit and hard to make
by accident.

**Independent Test**: With a backup of 40 games in 5 lists in the account and 12 games in 3 lists on the device, sign in
from Settings. Confirm the dialog appears with both options and both sets of numbers, that "Align to cloud" is first
and default, and that each option, run on its own, leaves exactly one side's data on both the device and the cloud.

**Acceptance Scenarios**:

1. **Given** a device with user data (at least one saved game, more than one list, or an owned platform) and an account
   with a backup the device is not paired with, **When** the user signs in from Account & backup, **Then** a dialog
   asks them to choose between "Align to cloud" and "Overwrite cloud", and nothing is written on either side until they
   choose.
2. **Given** that dialog, **When** the user reads it, **Then** "Align to cloud" is the first and default option, each
   option states what it deletes, the device's side gives the number of saved games, lists and owned platforms it
   would lose, and the cloud side gives the number of games and lists the backup holds.
3. **Given** that dialog, **When** the user chooses "Align to cloud", **Then** the cloud backup replaces the device's
   lists, saved games and owned platforms, the cloud backup is unchanged, and the result says what was restored.
4. **Given** that dialog, **When** the user chooses "Overwrite cloud", **Then** the device's data replaces the cloud
   backup, the device's data is unchanged, and the result says the backup was made.
5. **Given** either choice has succeeded, **When** the user looks at the automatic backup status, **Then** it is no
   longer paused for "account has another backup", and a later change is backed up by itself (if the automatic backup
   is on).
6. **Given** that dialog, **When** the user dismisses it (closes it, taps outside it, or uses back), **Then** nothing is
   written on either side, the user stays signed in, the automatic backup stays paused as it is today with its reason
   shown, and the manual Restore and Back up actions work as before.
7. **Given** that dialog, **When** the user taps an option, **Then** it is only selected and nothing runs. **When** a
   single tap lands anywhere else in the dialog, **Then** neither copy runs. A copy runs only from the confirm button,
   which names the selected option.

---

### User Story 3 - Nothing to bring back means nothing changes (Priority: P2)

A user signs in to an account that has no backup yet, or to the account this device is already paired with (they
signed out and back in with the same account). Signing in behaves as it does today: it says they are signed in, asks
nothing and restores nothing.

**Why this priority**: These cases must stay quiet so the new behaviour does not add questions where the device and the
cloud already agree, or where there is nothing to protect. They are less common than stories 1 and 2 but must not
regress.

**Independent Test**: Sign in to a fresh account with no backup and confirm only "signed in" is shown. Then, on a device
paired with an account, sign out, change nothing, sign back in to the same account, and confirm no dialog and no
restore.

**Acceptance Scenarios**:

1. **Given** an account with no backup, **When** the user signs in from Account & backup, **Then** the result is the
   usual "signed in", nothing is restored, and the automatic backup behaves as it does today (it backs up the device's
   data if it is on and the device has data).
2. **Given** a device already paired with the account, **When** the user signs in to that account again, **Then** no
   dialog is shown and nothing is restored, whatever the device holds.
3. **Given** a device paired with account A, **When** the user signs in to account B, which has a backup, **Then**
   stories 1 and 2 apply to account B as for any unpaired account.

---

### User Story 4 - A failure never leaves me half-restored or signed out (Priority: P1)

The connection drops, the cloud service times out, or the backup cannot be read (damaged, or made by a newer version
of the app). The device's data stays exactly as it was, the user stays signed in, they are told what failed in words
they understand, and they can try again.

**Why this priority**: A restore or a back-up that runs on its own right after sign-in must be at least as safe as the
manual ones. A half-applied copy would be the worst outcome of the whole feature.

**Independent Test**: Sign in on an empty device with the network cut just after sign-in, confirm the device is
unchanged, the user is signed in and a retry is offered; restore the network, retry, and confirm the restore completes.
Repeat for "Align to cloud" and "Overwrite cloud" on a device with data.

**Acceptance Scenarios**:

1. **Given** the check for a backup fails just after sign-in (offline, timeout), **When** it fails, **Then** the user
   stays signed in, is told the backup could not be checked, and can retry; nothing is written on either side.
2. **Given** an automatic restore (story 1) or "Align to cloud" fails part-way, **When** it fails, **Then** the
   device's data is exactly what it was before, the cloud backup is untouched, the user is told what failed, and can
   retry.
3. **Given** "Overwrite cloud" fails part-way, **When** it fails, **Then** the device's data is untouched, the cloud
   holds either its previous backup or none of the new one (never a mix), the user is told what failed, and can retry.
4. **Given** a backup made by a newer version of the app, or one that cannot be read, **When** a restore is attempted,
   **Then** the device's data is untouched and the message says the backup cannot be restored by this version (or
   cannot be read), as the manual restore does.
5. **Given** any of these failures, **When** the user chooses not to retry, **Then** the device stays unpaired with the
   account, the automatic backup stays paused as it is today, and the manual Restore and Back up actions still work.

---

### Edge Cases

- **Precedence**: the cases are checked in a fixed order: the account has no backup → nothing happens; the device is
  already paired with this account → nothing happens; the device has no user data → restore without asking; otherwise
  → ask. A paired device is never asked, even if its data and the cloud differ (another device may have backed up since);
  that is the "last backup wins" rule of specs 016 and 024, unchanged.
- **Paired device that is now empty**: a device paired with the account whose data the user deleted is not restored
  on sign-in (it is paired, so nothing happens). The manual Restore remains available.
- **Empty backup in the cloud**: an account whose backup holds no saved game is still a backup. On a device with data
  the dialog is still shown; the cloud side's numbers (0 games) make the consequence of "Align to cloud" plain.
- **Renamed or customised default list**: a device whose only data is a renamed default list, or one with a cover,
  counts as having no data and is restored without asking (known deviation in `docs/tech-debt.md`, out of scope).
- **Leaving the screen before choosing**: closing Account & backup, or the app, while the dialog is open counts as
  deciding later (story 2, scenario 6). The dialog is not shown again on its own; the paused status and the manual
  actions remain.
- **Leaving the screen or killing the app during a copy**: the copy either completes or leaves both sides as they were;
  it is never half-applied (the existing restore and back-up guarantees).
- **Automatic backup running at the moment of sign-in**: the restore or back-up waits for, or never overlaps, any other
  backup operation; an automatic backup never runs between the check and the copy.
- **Data restored by this feature**: does not count as a user change and does not start an automatic backup of what was
  just restored (spec 024, FR-006).
- **Automatic backup switched off, or unavailable**: the restore on sign-in and the choice still happen; "the
  automatic backup resumes" applies only when it is on.
- **Second sign-in method linked to the same account**: linking a method is not a sign-in to a new account and asks
  nothing.
- **Sign-in cancelled by the user**: as today, nothing is shown and nothing happens.
- **Session expires between sign-in and the choice**: nothing is written, and the screen returns to its signed-out
  state with the sign-in button.
  - **While the choice dialog is open**: the dialog closes with it.
  - **During a step**: the step fails, and its message says to sign in again. No retry is offered, because only a new
    sign-in can fix it.

## Requirements *(mandatory)*

### Functional Requirements

**When it runs**

- **FR-001**: After a successful sign-in started from Settings → Account & backup, the app MUST check whether the
  signed-in account has a cloud backup and whether this device is already paired with that account, and act according
  to FR-003 to FR-006, in that order of precedence.
- **FR-002**: The first-launch sign-in page (spec 023), linking a second sign-in method, and the re-authentication that
  deletes an account MUST NOT trigger this behaviour. The first-launch page keeps its current behaviour.

**What it does**

- **FR-003**: When the account has no backup, the app MUST NOT restore or ask anything; it MUST report the sign-in as
  it does today.
- **FR-004**: When the device is already paired with the signed-in account, the app MUST NOT restore or ask anything,
  whatever the device holds.
- **FR-005**: When the account has a backup, the device is not paired with it, and the device has no user data (no
  saved game in any list, no list beyond the default wishlist, no owned platform), the app MUST restore the backup
  without asking, and MUST tell the user that a restore happened and how many games and lists it brought back.
- **FR-006**: When the account has a backup, the device is not paired with it, and the device has user data, the app
  MUST ask the user to choose between "Align to cloud" and "Overwrite cloud" before writing anything on either side.

**The choice**

- **FR-007**: "Align to cloud" MUST replace the device's lists, saved games, list membership, default wishlist and owned
  platforms with the cloud backup, leaving the cloud backup unchanged.
- **FR-008**: "Overwrite cloud" MUST replace the cloud backup with the device's current data, leaving the device's data
  unchanged.
- **FR-009**: Neither option MUST combine data from both sides: each is a one-way copy of one whole side onto the other.
- **FR-010**: The dialog MUST present "Align to cloud" first and as the default (emphasised) option, and "Overwrite
  cloud" second, marked as the destructive one for the cloud copy.
- **FR-011**: Each option MUST state in plain words what it deletes and where: "Align to cloud" deletes the data on
  this device, with the number of saved games, lists and owned platforms on the device; "Overwrite cloud" deletes the
  backup in the account, with the number of games and lists it holds. A number that cannot be known MUST be left out
  rather than guessed.
- **FR-012**: The dialog MUST NOT run either option except by an explicit tap on its confirm button, which names the
  selected option. Tapping an option MUST only select it. Dismissing the dialog (closing, back, tapping outside) MUST
  write nothing, keep the user signed in, and leave the automatic backup paused with its current reason.
- **FR-013**: After dismissal, the dialog MUST NOT reappear by itself until the next sign-in from Account & backup. The
  manual Restore (with its existing confirmation) and Back up actions MUST keep working and, as today, either of them
  pairs the device with the account.

**After a choice or an automatic restore**

- **FR-014**: A successful automatic restore, "Align to cloud" or "Overwrite cloud" MUST pair the device with the
  signed-in account exactly as the manual Restore and Back up do, so the automatic backup is no longer paused for
  "account has another backup".
- **FR-015**: The account screen MUST show the result: the backup card shows the backup now in the cloud, as after
  the manual actions, and the dialog that followed the sign-in says the data was restored (with what came back) or the
  backup was made. It is the same dialog that reports the sign-in today, so the user follows one dialog from the tap to
  the outcome, and a failure can offer its retry there (FR-018).
- **FR-016**: While the check, the restore or the back-up runs, the screen MUST show that it is in progress, and no
  other cloud action (sign-out, account deletion, manual Restore or Back up) MUST start until it ends.

**Safety and failure**

- **FR-017**: The feature MUST use the app's existing restore and back-up operations, with their existing safety rules:
  the all-or-nothing restore, the backup that leaves the previous one intact on failure, the pairing record, the
  device-has-data check, and the single lock that keeps one backup operation at a time. It MUST NOT add another way of
  writing either side.
- **FR-018**: A failure at any step (checking for a backup, restoring, backing up) MUST leave the device's data exactly
  as it was, MUST keep the user signed in, MUST say what failed through the app's existing error messages, and MUST
  offer a retry of the step that failed.
- **FR-019**: A restore of a backup that is unreadable or was made by a newer version of the app MUST fail as the
  manual restore does, with the device's data untouched.
- **FR-020**: After a failure the user does not retry, the device MUST stay unpaired and the automatic backup MUST stay
  paused, as it is today.

**Platforms and text**

- **FR-021**: The behaviour MUST be the same on every platform where sign-in from Account & backup exists (Android and
  iOS today), with the same rules, texts and order of precedence.
- **FR-022**: Every new user-visible text (the dialog title, both options, their consequences with counts, progress,
  results and failures) MUST come from string resources, with plural forms where a number is shown, in every language
  the app ships.

### Key Entities

- **Sign-in outcome**: what happened after a sign-in from Account & backup: signed in with nothing to do, restored
  automatically (with what came back), waiting for the user's choice, or failed at a step (with the cause and a retry).
- **Copy direction**: the user's choice when both sides hold data. "Align to cloud" (cloud → device) or "Overwrite
  cloud" (device → cloud). One direction per choice, never both.
- **Local data summary**: how many saved games, lists and owned platforms the device holds; whether that counts as "no
  user data" follows the existing rule.
- **Backup summary**: what the account's backup holds (when it was made, how many lists, how many games), as already
  shown on the account screen.
- **Device and account pairing**: as in spec 024. Whether this device and the account have been brought together by a
  restore or a back-up; it decides whether sign-in asks anything and whether the automatic backup is paused.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: On a device with no user data, signing in from Account & backup to an account with a backup ends with the
  backup's data on the device and the automatic backup not paused, with no tap beyond the sign-in itself, in 100% of
  tested runs.
- **SC-002**: On a device with user data, no data on either side is deleted without the user explicitly tapping one of
  the two options, in 100% of tested runs (including dismissing, pressing back, tapping outside the dialog, leaving the
  screen and killing the app).
- **SC-003**: After either choice, the device and the cloud hold the same lists and games (those of the chosen side),
  and a further change is backed up automatically when the automatic backup is on, in 100% of tested runs.
- **SC-004**: In every tested failure (offline, timeout, unreadable backup, newer-version backup, session expired), the
  device's data is identical to its state before the attempt, the user is still signed in, and a retry is offered, in
  100% of runs.
- **SC-005**: Signing out and back in to the same account on a paired device shows no dialog and restores nothing, in
  100% of runs.
- **SC-006**: A user shown the dialog for the first time can say, without help, which option keeps the cloud backup
  and how many games each option would delete, in a walkthrough with at least 5 people.
- **SC-007**: For a collection of the size spec 016 targets, the automatic restore after sign-in finishes within the
  same time as a manual restore of the same backup.

## Assumptions

- **Builds on specs 016 and 024**: the account, the sign-in, the backup's contents, the all-or-nothing restore, the
  single backup per account, the manual Restore and Back up, the automatic backup, and the device-and-account pairing
  are unchanged. This feature only decides, right after a sign-in from Settings, whether to run the existing restore
  or back-up, and asks the user when both sides hold data.
- **"Overwrite cloud" needs no second confirmation**: the device has data by definition, so the empty-backup
  confirmation of the manual Back up does not apply, and the dialog is the confirmation.
- **"Align to cloud" needs no second confirmation**: the dialog already states what is deleted, so the manual
  Restore's confirmation is not shown again on top of it.
- **Counts**: the device's numbers (saved games, lists, owned platforms) are read on the device. The cloud's numbers
  are the ones the account screen already shows (games and lists); the backup summary does not hold the number of
  owned platforms, so that number is not shown for the cloud side.
- **"No user data"**: the existing rule (only the seeded default wishlist, no saved game, no owned platform) is reused
  as it is, including its known limit for a renamed or customised default list (`docs/tech-debt.md`).
- **Deciding later**: a dismissed choice is not asked again until the next sign-in from Account & backup. The paused
  status already shown in Settings is how the user learns that nothing is being saved; the manual Restore and Back up
  are how they settle it later.
- **Languages**: the app currently ships its strings in English only; new strings follow the same set.
- **Desktop**: if a desktop build with sign-in exists when this ships, it follows the same shared rules; this spec does
  not add sign-in to any platform that lacks it.
- **Out of scope**: merging the two sides, changing what counts as "no data", the Pro feature gating, any change to the
  backup format, conflict detection between two paired devices, and the first-launch sign-in page (spec 023).
