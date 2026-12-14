# Feature Specification: Continuous Automatic Backup

**Feature Branch**: `024-continuous-auto-backup`

**Created**: 2026-12-05

**Status**: Draft

**Input**: User description: "Implement the backlog item 'Continuous automatic backup to Firebase on data changes'. Today the cloud backup (spec 016) is manual: the user has to open Settings and tap 'Back up now', so anyone who forgets loses recent changes when a phone is lost or replaced. The app should keep the cloud backup up to date by itself: when the user's lists, saved games or owned platforms change, the app saves a fresh backup shortly afterwards, grouping rapid-fire changes (a bulk import) into one backup. It only runs when the user is signed in, quietly skips when offline and tries again later, and the manual 'Back up now' keeps working. Settings shows when the last backup happened and whether the automatic backup is working."

## Clarifications

### Session 2026-12-07

- Q: When the user turns automatic backup on and the device already holds changes that were never backed up, should the app back those up right away? → A: Yes. Turning the switch on starts one backup after the usual 5-second wait, if the device differs from the last backup and the account is not paused.
- Q: When the user turns the switch on for the first time, should a confirmation dialog block the switch until they accept, or should the switch turn on at once with a short note? → A: A confirmation dialog the first time. The switch turns on only if the user accepts; if they cancel it stays off. The dialog is not shown again on this device.
- Q: If the user signs out and later signs back in to the same account on the same device, should the automatic backup stay active or pause again? → A: It stays active. The pairing is remembered per account on this device and survives sign-out; only a different account triggers the pause rules again.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - My changes reach the cloud without my doing anything (Priority: P1)

A signed-in user who has switched automatic backup on adds a game to a list, changes a game's status, or
renames a list, and carries on using the app. A few seconds after they stop making changes, the app saves a new
backup to their account by itself. They never open Settings to do it. If they lose the phone an hour later,
the changes made just before are in the backup.

**Why this priority**: This is the whole feature. Without it the user is back to remembering to tap "Back up
now", which is exactly what the feature is meant to remove.

**Independent Test**: Sign in, switch automatic backup on, add a game to a list, wait about ten seconds, and
confirm Settings shows a last-backup time newer than the change. Restore that backup on another device and
confirm the new game is there.

**Acceptance Scenarios**:

1. **Given** a signed-in user with automatic backup on, **When** they add, remove or change a saved game (its
   status, priority, notes or list), **Then** a new backup containing that change is saved without any action
   from them.
2. **Given** the same user, **When** they create, rename or delete a list, change a list's cover photo,
   or change which list is the default wishlist, **Then** a new backup containing that change is saved.
3. **Given** the same user, **When** they change the platforms they own, **Then** a new backup containing that
   change is saved.
4. **Given** the same user, **When** they only search, browse Discover, open a game's details, or change an
   app setting, **Then** no backup is made, because none of that is part of a backup.
5. **Given** an automatic backup that succeeds, **When** the user opens Settings, **Then** the last-backup time
   is the time of that automatic backup.

---

### User Story 2 - Bursts of changes become a single backup (Priority: P1)

A user adds ten games in a minute, or applies a change that touches many games at once. The app does not upload
ten times: it waits until the changes stop for a short moment and then saves one backup that contains all of
them.

**Why this priority**: Without grouping, every tap is a full upload, which wastes battery and data, can hit
the cloud service's usage limits, and makes the backup status flicker. It is what makes "back up on every change"
practical.

**Independent Test**: Make ten changes about two seconds apart and confirm that exactly one backup is saved,
after the last change plus the short wait, and that it contains all ten.

**Acceptance Scenarios**:

1. **Given** automatic backup on, **When** the user makes several changes with less than 5 seconds between one
   and the next, **Then** one backup is saved, 5 seconds after the last change, containing all of them.
2. **Given** a backup in progress, **When** the user makes another change, **Then** that change is not lost: a
   further backup follows after the current one finishes, and the two never run at the same time.
3. **Given** a long unbroken run of changes (for example a bulk import), **When** the run keeps going, **Then**
   the backup still happens at a bounded interval instead of waiting forever for the changes to stop.

---

### User Story 3 - It stays out of the way when it cannot work (Priority: P1)

The user is offline, the session has expired, or the cloud service is unavailable. The app never shows an error
dialog for a background backup and never makes the app slower or the data change; it just keeps the pending
change and tries again at the next opportunity. Once the connection is back, the cloud catches up without the
user doing anything.

**Why this priority**: A background feature that interrupts the user, or loses a change because it was offline
when it happened, is worse than no automatic backup. Phones are offline often.

**Independent Test**: Turn the network off, make a change, wait past the 5-second window, confirm nothing is shown
and the app works normally; turn the network on and confirm the change is backed up without further action.

**Acceptance Scenarios**:

1. **Given** automatic backup on and the device offline, **When** the user makes a change, **Then** no error is
   shown, and the change is backed up once the device is back online and the app is open.
2. **Given** a change that has not been backed up yet, **When** the app is closed and opened again, **Then** the
   pending change is backed up after the app opens (it is not forgotten because no further change was made).
3. **Given** a signed-out user, **When** they change their data, **Then** no backup is attempted and no message
   is shown.
4. **Given** the session expires while the user is signed in, **When** an automatic backup is due, **Then** it is
   skipped, Settings shows that the user needs to sign in again, and the data on the device is unchanged.
5. **Given** an automatic backup that fails for any reason, **When** it fails, **Then** the previous backup in the
   cloud stays intact and restorable (as for a manual backup) and the app retries later.

---

### User Story 4 - I can see whether it is working, and turn it off (Priority: P2)

In Settings, under Account & backup, a signed-in user finds a switch for automatic backup, the time of the last
successful backup, and a short status that says whether the automatic backup is up to date, saving, waiting for
a connection, paused, or has a problem. The manual "Back up now" and "Restore" actions keep working exactly as
before, whether the switch is on or off.

**Why this priority**: The backup runs silently, so the user needs one place to see that it is alive and a way to
stop it. It is secondary to the backup itself working.

**Independent Test**: Open Settings while signed in, turn the switch on and off, make a change and watch the
status move through saving to up to date, then go offline and confirm the status says it is waiting for a
connection.

**Acceptance Scenarios**:

1. **Given** a signed-in user, **When** they open Account & backup, **Then** they see the automatic backup
   switch, its current state, and the last successful backup time.
2. **Given** the switch off, **When** the user changes their data, **Then** nothing is backed up automatically,
   and "Back up now" still works.
3. **Given** the switch on, **When** the user taps "Back up now" or "Restore", **Then** the action behaves exactly
   as it does today and does not clash with a backup the app is making by itself.
4. **Given** a signed-out user, **When** they open Settings, **Then** they see no automatic backup switch (the
   sign-in options are shown, as today).
5. **Given** an automatic backup in progress, **When** the user looks at the status, **Then** it shows that it is
   saving, and once it finishes it shows up to date with the new time.
6. **Given** a signed-in user whose device holds changes that were never backed up (made while the switch was off,
   or before the first backup) and whose account is not paused, **When** they turn the switch on, **Then** one
   backup of the current data is saved 5 seconds later without any further change from them. If the device already
   matches the last backup, no backup is made.
7. **Given** a signed-in user who has never turned the switch on, **When** they turn it on, **Then** a
   confirmation dialog explains that their data will be saved to their account automatically; accepting turns the
   switch on, cancelling leaves it off. **When** they turn it off and on again later, **Then** no dialog is shown.

---

### User Story 5 - A new device never wipes the backup I already have (Priority: P1)

A user installs the app on a new phone, signs in to the account that already has a backup, and the phone only
holds an empty or freshly seeded wishlist. The automatic backup must not treat that empty state as "the latest
data" and overwrite the real backup in the cloud. It stays paused until the device and the account's backup have
been brought together by the user's own choice (a restore, or a manual backup that deliberately replaces the cloud
copy).

**Why this priority**: Automatic backup writes without being asked. On a new device it could silently destroy the
only copy of a user's collection. Losing data is the one failure this feature must never cause, so it is a
P1 safety condition and not an option.

**Independent Test**: With a backup of 50 games in the account, sign in on a fresh install, switch automatic
backup on, make one change, and confirm the cloud backup still holds the 50 games. Then restore, make a change,
and confirm the automatic backup now runs and includes the restored games plus the change.

**Acceptance Scenarios**:

1. **Given** an account that has a backup and a device that has never been backed up to or restored from that
   account, **When** the user signs in and the automatic backup is on, **Then** no automatic backup replaces the
   cloud copy, and Settings says the automatic backup is paused and why.
2. **Given** that paused state, **When** the user restores the cloud backup, or makes a manual backup (after its
   confirmation) that replaces the cloud copy, **Then** the automatic backup becomes active from then on.
3. **Given** an account that has no backup yet, **When** a signed-in user with data on the device turns the
   switch on, **Then** the first automatic backup runs normally; there is nothing to protect.
4. **Given** a device whose data is empty (no lists beyond the seeded default, no saved games, no owned
   platforms), **When** a change leaves it empty, **Then** no automatic backup replaces an existing backup with an
   empty one.
5. **Given** a user who signs out and signs in with a different account, **When** the new account already has a
   backup, **Then** the pause rules above apply again for that account.
6. **Given** a user whose device and account were already brought together, **When** they sign out and later sign
   back in to the same account on the same device, **Then** the automatic backup is not paused again.

---

### Edge Cases

- **Restore must not trigger a backup**: the data a restore writes to the device is not a user change, so it does
  not start an automatic backup of what was just restored.
- **Account deletion**: after the account is deleted, no automatic backup runs, and a later change must not
  recreate a backup (the user is signed out).
- **Sign-out mid-backup**: an automatic backup in progress when the user signs out stops without leaving a
  half-written backup; the previous backup stays intact.
- **Manual and automatic backups collide**: they never run at the same time; the user's manual action is never
  rejected because an automatic backup was running, and is never silently dropped.
- **App killed during an automatic backup**: the previous backup is still intact and restorable, as for a manual
  backup; the change is backed up again on the next opening.
- **Two devices on the same account**: the last backup wins, with no merging, as in spec 016. Two devices with
  automatic backup on can overwrite each other's changes; the app does not try to prevent that in this version.
- **A collection too large to back up**: the automatic backup is refused as the manual one is, Settings shows the
  problem, and the app does not retry on every change.
- **A backup that keeps failing for a reason that retrying will not fix**: the app does not retry in a tight loop;
  it waits until the next change or the next app opening, and Settings keeps showing the problem.
- **Switch turned off while a backup is waiting or running**: a waiting backup is cancelled; one already running is
  allowed to finish so the cloud copy is never left half-written.
- **Cloud usage**: a day of heavy editing must not exhaust the cloud service's free allowance for one user.
- **Bulk changes that arrive faster than the backup finishes**: changes are folded into the next backup, never
  queued as one backup per change.

## Requirements *(mandatory)*

### Functional Requirements

**Triggering**

- **FR-001**: While a user is signed in and automatic backup is on, the app MUST save a new backup after a change
  to anything a backup contains: lists (including the default-wishlist choice and cover photo), saved games
  (including status, priority, notes and which lists they belong to), and owned platforms.
- **FR-001a**: Turning automatic backup on MUST count as a trigger: when the device holds data that differs from
  the last backup, one backup MUST follow after the usual 5-second wait, unless the account is paused (FR-008) or
  the device holds nothing a backup covers (FR-009). Changes made while the switch was off MUST be tracked as
  pending so this backup includes them.
- **FR-002**: A change to anything outside a backup's scope (search history, app settings, cached game data,
  Discover, release reminders) MUST NOT start a backup.
- **FR-003**: The app MUST group changes made close together into a single backup: it MUST wait until no change
  has been made for 5 seconds, then back up once, covering every change made in the meantime.
- **FR-004**: A continuous run of changes MUST NOT postpone the backup indefinitely; a backup MUST happen within
  a bounded time of the first unsaved change.
- **FR-005**: Only one backup (manual or automatic) MUST run at a time. A change made while a backup runs MUST be
  covered by a further backup afterwards, and MUST NOT be lost.
- **FR-006**: Data restored from the cloud MUST NOT count as a change and MUST NOT start an automatic backup.

**Conditions and safety**

- **FR-007**: An automatic backup MUST NOT run when the user is signed out, and signing out, or deleting the
  account, MUST stop any pending automatic backup.
- **FR-008**: An automatic backup MUST NOT replace an existing cloud backup unless the device and that account have
  been brought together by the user (a restore, or a manual backup after its confirmation), or the account has no
  backup yet. Until then the automatic backup is paused for that account on that device and Settings says so.
- **FR-009**: An automatic backup MUST NOT replace an existing cloud backup with an empty one. When the device
  holds nothing a backup covers, no automatic backup is made.
- **FR-010**: A failed automatic backup MUST leave the previous cloud backup intact and restorable, exactly as a
  failed manual backup does.
- **FR-011**: An automatic backup MUST NOT change any data on the device.

**Offline and retry**

- **FR-012**: When the device is offline, or the backup fails, the change MUST stay pending, the user MUST NOT be
  interrupted by a dialog, a banner or a sound, and the app MUST retry at the next opportunity: the next change, a
  return of the connection while the app is open, or the next time the app is opened.
- **FR-013**: A change made and not yet backed up MUST NOT be forgotten when the app is closed; it MUST be backed up
  the next time the app is opened and the conditions allow it.
- **FR-014**: A failure that retrying cannot fix (a session that needs a new sign-in, a collection that is too
  large) MUST NOT be retried repeatedly; it MUST be shown in Settings and retried only on the next change or
  opening of the app.
- **FR-015**: The automatic backup MUST work on every platform that offers cloud backup, with the same rules. A
  platform that cannot run work while the app is closed MUST still back up pending changes the next time the app
  is open, without claiming to back up in the background.

**Settings and control**

- **FR-016**: Settings, under Account & backup, MUST let a signed-in user switch automatic backup on and off. The
  choice MUST be remembered on the device.
- **FR-017**: Settings MUST show the time of the last successful backup (manual or automatic) and the state of the
  automatic backup: up to date, saving, waiting for a connection, paused (with the reason), or a problem (with
  its cause).
- **FR-018**: The manual "Back up now" and "Restore" actions MUST keep working as in spec 016 whether the switch is
  on or off, including their confirmations.
- **FR-019**: A signed-out user MUST NOT see the automatic backup switch or status.
- **FR-020**: Turning the switch off MUST cancel a waiting backup; a backup already running MUST be allowed to
  finish.
- **FR-021**: All new user-facing text MUST be localized like the rest of the app, with no text hard-coded in logic
  or models.

**Availability**

- **FR-022**: Automatic backup MUST be available only while a single on/off availability flag allows it. In this
  version the flag is a fixed value set in the app's build configuration, not something a user or a remote
  service can change. While it is off, the automatic backup switch and status are not shown in Settings and no
  automatic backup runs, whatever the user's earlier choice was. When the "Pro feature unlock system" exists, it
  replaces the fixed value, and nothing else about this feature changes.
- **FR-022a**: With the flag on, the feature MUST behave as every other requirement describes. The same
  decision point MUST be the only place that decides whether the feature is available.

**Privacy**

- **FR-023**: An automatic backup MUST store exactly what a manual backup stores, for the same account, and
  nothing more. The first time the user turns the switch on, the app MUST show a confirmation dialog saying that
  their data will be saved to their account without asking each time. The switch MUST turn on only if they accept;
  if they cancel, it stays off and nothing is backed up. Once accepted, the dialog MUST NOT be shown again on that
  device, and later changes of the switch need no confirmation.

### Key Entities

- **Automatic backup setting**: the user's choice, per device, of whether the app backs up by itself. Off until
  the user turns it on. Only meaningful while signed in. Also remembers, per device, whether the user has already
  accepted the first-time confirmation.
- **Pending change**: the fact that the user's data differs from the last backup. Cleared by a successful backup.
  Survives the app being closed, and is recorded whether the switch is on or off.
- **Backup status**: what Settings shows about the automatic backup: up to date, saving, waiting for a
  connection, paused (and why), or a problem (and its cause). Together with the time of the last successful
  backup.
- **Device and account pairing**: whether this device and the signed-in account's backup have been brought
  together by the user (a restore or a confirmed manual backup). Until they have, and the account already has a
  backup, the automatic backup is paused. It is remembered per account on the device and survives sign-out; signing
  in to a different account starts unpaired for that account.
- **Backup** and **Local data**: as in spec 016. The single snapshot per account, and what the device holds in the
  same scope.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: After a user makes a change with the switch on, signed in and online, the cloud backup contains that
  change within 15 seconds in 95% of cases, with no action from the user.
- **SC-002**: A burst of 20 changes made less than 5 seconds apart results in exactly one backup, and that backup
  contains all 20.
- **SC-003**: A change made while offline is in the cloud backup within 30 seconds of the app being online again
  and open, in 100% of tested cases, without the user doing anything.
- **SC-004**: In every tested case where the device is empty or freshly seeded and the account already holds a
  backup (new install, reinstall, different account), the cloud backup still holds its original data after any
  amount of automatic backup activity, in 100% of runs.
- **SC-005**: In every tested failure case (offline, session expired, app killed mid-backup, cloud unavailable), the
  stored backup is identical to its state before the attempt, and the user is shown no error dialog, in 100% of
  runs.
- **SC-006**: A user can tell whether their data is safely backed up by opening Settings and reading the status and
  last-backup time, without tapping anything, and can turn the feature off in two taps from Settings.
- **SC-007**: Over a day of heavy use (200 changes in bursts), a single user causes no more than 60 automatic backups
  and the app shows no slowdown or visible lag while they happen.
- **SC-008**: Switching the feature off stops automatic backups: after the switch is off, 100% of further changes
  produce no automatic backup, and "Back up now" still works.

## Assumptions

- **Builds on spec 016**: the account, sign-in, the contents of a backup, its all-or-nothing behaviour, the single
  backup slot per account and the manual "Back up now" and "Restore" are unchanged. This feature only adds a way
  to start the same backup by itself. Spec 016's "no automatic or background backup" rule is replaced by this
  feature, and only when the user switches it on.
- **Availability (owner's decision, 2026-12-07)**: the feature ships behind a fixed on/off flag (FR-022), not behind
  the "Pro feature unlock system" of the backlog, which does not exist yet and is a separate feature. The flag
  stays off in releases until the owner decides to turn it on, or until the Pro system takes over the decision.
  Everything in this spec describes the behaviour with the flag on.
- **Opt-in**: the switch is off by default and the user turns it on. A backup the user did not ask for uploads
  their data, so the choice is theirs (FR-023). Whether to offer it automatically after the first sign-in is a
  later decision.
- **Same safeguards as the manual backup**: the existing confirmation before replacing a backup with an empty one
  is kept for the manual action; the automatic one never does it (FR-009).
- **Grouping window**: 5 seconds without a change, as requested in the backlog. The upper bound for a continuous
  run of changes (FR-004) is set during planning; one minute is the working figure.
- **Retry**: "the next opportunity" means the next change, the connection returning while the app is open, or the
  next opening of the app. No system-scheduled background retry is promised on platforms that do not give the app
  one; any extra background scheduling on a platform that does is a plan-level improvement, not a requirement.
- **Last-backup time**: spec 016 does not store the time of the last backup on the device; it reads it from the
  cloud. This feature adds it on the device, and both the manual and the automatic backup write it.
- **Two devices**: no conflict detection between devices; last backup wins (spec 016). Automatic backup makes
  overwrites more likely and this is accepted for this version.
- **Related backlog item**: "Restore the backup automatically on sign-in" is a separate feature. This one only has
  to be safe in the meantime: a paused backup (FR-008) is the protection until that feature exists, and the two
  can share the same notion of "device and account brought together".
- **Known gap carried over**: a device with only the seeded default list counts as having no data
  (`docs/tech-debt.md`). FR-009 relies on the same notion and inherits that limit.
- **Out of scope**: merging data from several devices, live sync between devices, a backup history, backing up
  search history or settings, a user-set schedule, and a "back up only on Wi-Fi" option.
- **Offline**: the app's existing offline behaviour is unchanged; only the cloud backup needs a connection.
