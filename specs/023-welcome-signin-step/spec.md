# Feature Specification: Sign-in Step in the Welcome Flow

**Feature Branch**: `023-welcome-signin-step`

**Created**: 2026-12-03

**Status**: Draft (revised 2026-12-03: sign-in moved to the start of the flow, restore brought into scope)

**Input**: User description: "implementiamo il punto 5 di docs/backlog.md (sign-in step in the welcome flow)", revised
by the owner: sign in early so a restored backup can pre-fill the platform step; signing in restores the backup
automatically; Skip stays gone even for "Continue without an account".

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Returning user signs in and gets their data back (Priority: P1)

A user reinstalls the app or opens it on a new device. On the welcome flow's second page, right after the welcome
page, they sign in with the account provider of their platform. If the account has a cloud backup, it is restored
automatically, with no confirmation and no "start fresh" choice. The user then pages through the rest of the tour,
and the platform step opens already showing the platforms they owned.

**Why this priority**: This is the point of signing in early: the user does not set up again what they already had.

**Independent Test**: Install fresh, sign in on page 2 with an account that has a backup, and confirm the restore
completes and the platform step shows the backed-up selection.

**Acceptance Scenarios**:

1. **Given** a first launch, **When** the user reaches the second page, **Then** it offers the sign-in provider of
   the current platform.
2. **Given** the sign-in page, **When** the user signs in with an account that has a backup, **Then** the backup is
   restored automatically, the page shows progress while it runs, and then says it is done.
3. **Given** a restored backup, **When** the user reaches the platforms step, **Then** the platforms from the backup
   are already selected.
4. **Given** a sign-in or restore in progress, **When** the user waits, **Then** the page shows progress and
   accepts neither a second attempt, nor going back, nor swiping to another page.

---

### User Story 2 - New user signs in with no backup (Priority: P1)

A user with no backup signs in on page 2. Nothing is restored, the page confirms they are signed in, and they carry
on with the tour. From then on the app can use their account for backups.

**Why this priority**: Gets the cloud account set up from the first minute, which was the original goal.

**Independent Test**: Sign in on page 2 with an account that has no backup, then finish the flow and confirm
Settings → Account & backup shows the account.

**Acceptance Scenarios**:

1. **Given** the sign-in page, **When** the user signs in with an account without a backup, **Then** the page
   confirms the sign-in, says nothing about restoring, and the user can go on.
2. **Given** a signed-in user, **When** they finish the tour, **Then** Settings → Account & backup shows the
   account.

---

### User Story 3 - Never trapped, never skipped (Priority: P1)

On first launch no page has a "Skip". The sign-in page offers "Continue without an account", which only moves to the
next page: it is not a skip, and the rest of the tour is still shown. It is available whenever sign-in has not
happened, so cancelling, an error, being offline, or a device with no usable account can never block the user.

**Why this priority**: A mandatory page with no exit would lock users out of the whole app, and the owner wants the
tour itself to be unskippable.

**Independent Test**: On page 2, cancel the provider dialog, then repeat offline; in each case confirm the user sees
an explanation, can retry, and can continue to page 3 and finish the tour.

**Acceptance Scenarios**:

1. **Given** a first launch, **When** the user is on any page, **Then** no "Skip" action is shown.
2. **Given** the sign-in page and no sign-in attempt yet, **When** the user taps "Continue without an account",
   **Then** the next page opens and the tour continues to its end.
3. **Given** the user cancels the provider dialog, **When** control returns, **Then** the page explains what
   happened and still offers sign-in again and "Continue without an account".
4. **Given** no connectivity, **When** the user tries to sign in, **Then** the page states that a connection is
   needed and offers the same two actions.
5. **Given** a restore that fails after a successful sign-in, **When** the failure is reported, **Then** the page
   says the backup could not be restored and that it can be restored from Settings → Account & backup, offers
   "Try again", and offers to continue. The device data is as it was before the restore started.

---

### User Story 4 - Replaying the tour from Settings (Priority: P2)

A user who already uses the app opens "Show welcome tour" from Settings. The tour behaves as it does today: no
sign-in page, "Skip" on every page.

**Why this priority**: Protects the existing behaviour. It needs the flow to tell first launch from a replay.

**Independent Test**: Open the tour from Settings; confirm Skip is on every page and the sign-in page never appears.

**Acceptance Scenarios**:

1. **Given** the tour replayed from Settings, **When** the user pages through it, **Then** no sign-in page appears
   and "Skip" is shown on every page.
2. **Given** the tour replayed from Settings, **When** the user finishes or skips it, **Then** they return to where
   they came from, as today.

---

### Edge Cases

- The app is killed during sign-in or restore: on relaunch the flow starts again at its first page (the flow is
  recorded as completed only when the user finishes it).
- The app is killed after a successful sign-in, mid-tour: on relaunch the flow starts again, the user is already
  signed in, and the sign-in page is left out. Nothing is restored a second time.
- The user goes back to the sign-in page after signing in: the page shows the signed-in state, with no second
  sign-in or restore.
- Back from the sign-in page returns to the welcome page; back from the first page behaves as it does today.
- A restore changes the selected platforms while the user is on an earlier page: the platforms step reflects the
  restored selection when reached.
- Provider differences: Google on Android and desktop, Apple on iOS; the page shows only what the platform offers.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: On first launch, the welcome flow MUST show a sign-in page as its second page, right after the welcome
  page. A replay MUST NOT show it.
- **FR-002**: The sign-in page MUST offer the sign-in provider of the current platform, with the same behaviour as
  sign-in in Settings → Account & backup.
- **FR-003**: On first launch the flow MUST NOT show a "Skip" action on any page. This deliberately replaces the
  earlier requirement (009, FR-004) of skipping from every page, for first launch only.
- **FR-004**: When the flow is replayed from Settings, the system MUST keep "Skip" available on every page.
- **FR-005**: The system MUST tell a first launch from a replay explicitly, not by inspecting navigation state.
- **FR-006**: A successful sign-in with an account that has a cloud backup MUST restore that backup automatically,
  without a confirmation and without a "start fresh" choice.
- **FR-007**: A successful sign-in with an account that has no backup MUST restore nothing and MUST NOT mention
  restoring.
- **FR-008**: While a sign-in or restore runs, the page MUST show progress and MUST prevent a second attempt,
  going back, and moving to another page.
- **FR-009**: "Continue without an account" MUST be offered on the sign-in page whenever the user is not signed in,
  and MUST only advance to the next page: the rest of the tour is still shown.
- **FR-010**: A cancelled or failed sign-in, being offline, or a device with no usable account MUST leave the page
  with an explanation, the option to sign in again, and "Continue without an account".
- **FR-011**: A failed restore MUST leave the device data exactly as it was before the restore, MUST say that the
  backup can be restored later from Settings → Account & backup, and MUST offer "Try again" and continuing.
- **FR-012**: After a successful restore, the platform step MUST show the restored selection.
- **FR-013**: The flow MUST be recorded as completed only when the user finishes it, never as a side effect of
  signing in or restoring.
- **FR-014**: When the user is already signed in as the flow starts, the system MUST leave the sign-in page out and
  MUST NOT restore anything.
- **FR-015**: Sign-in and restore errors MUST use the same wording as elsewhere in the app. All text on the new
  page MUST be localised like the rest of the app.

### Key Entities

- **Welcome flow launch kind**: first launch or replay from Settings. Decides the page list and whether Skip exists.
- **Account session**: the signed-in state, shared with Settings → Account & backup.
- **Cloud backup**: the user's saved data, which this flow now restores on sign-in. Includes the owned platforms.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A returning user goes from first launch to signed in with their data restored in under 2 minutes,
  without touching the platform picker.
- **SC-002**: In 100% of first-launch runs no "Skip" is visible on any page, and "Continue without an account"
  never ends the tour early; in 100% of replays Skip is visible on every page.
- **SC-003**: In every failure case (cancel, error, offline, no account, failed restore) the user can reach the app
  without reinstalling or clearing data.
- **SC-004**: The sign-in page never appears in a replay from Settings.
- **SC-005**: After a restore, 100% of the backed-up platforms are shown selected on the platform step.
- **SC-006**: A user who signed in during first launch sees the account as signed in in Settings with no further
  action.

## Assumptions

- The providers are the existing ones (Google on Android and desktop, Apple on iOS); none is added.
- On first launch the device holds no user data, so an automatic restore overwrites nothing the user cares about.
  Restoring in the flow therefore needs no confirmation (the same rule the Settings restore already uses for an
  empty device).
- The backup carries the owned platforms (the snapshot has them); confirming that restore writes them back is the
  first implementation task.
- Restore, backup and sign-in logic already exist for Settings and are reused, not re-specified.
- The Apple sign-in half has never run on a real device (`docs/tech-debt.md`), so the iOS sign-in and restore rows
  need a device and a Mac to verify.
- Existing users who completed the old flow are not shown the new page retroactively.
- No new module or dependency edge is expected: the account and backup use cases are in the layer onboarding already
  reaches. The sign-in button is in Settings today and must be shared, which the plan calls out.
