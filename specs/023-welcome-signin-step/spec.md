# Feature Specification: Sign-in Step in the Welcome Flow

**Feature Branch**: `023-welcome-signin-step`

**Created**: 2026-12-03

**Status**: Draft

**Input**: User description: "implementiamo il punto 5 di docs/backlog.md (sign-in step in the welcome flow)"

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Sign in during first launch (Priority: P1)

A new user opens the app for the first time and goes through the welcome flow. After the platforms and
reminders pages, a final page invites them to sign in with the account provider available on their device.
Once signed in, they finish the flow and land in the app with their cloud backup already available, instead
of having to discover Settings → Account & backup later.

**Why this priority**: This is the whole point of the feature: making the cloud backup available from the
very first minute.

**Independent Test**: Install the app fresh, walk through the welcome flow to the last page, sign in, and
confirm the flow ends and Settings shows the signed-in account.

**Acceptance Scenarios**:

1. **Given** a first launch, **When** the user reaches the end of the flow, **Then** the last page after
   Reminders offers the sign-in provider of the current platform.
2. **Given** the sign-in page, **When** the user signs in successfully, **Then** the welcome flow completes
   and the user lands in the app signed in.
3. **Given** a first launch, **When** the user is on any page of the flow, **Then** no "Skip" action is shown.
4. **Given** a sign-in in progress, **When** the user waits, **Then** the page shows a clear in-progress
   state and does not accept a second sign-in attempt.

---

### User Story 2 - Never trapped by a failed sign-in (Priority: P1)

Because the first-launch flow cannot be skipped, the sign-in page must always offer a way forward when
signing in cannot succeed: the user cancels the provider dialog, a sign-in fails, the device is offline, or
no provider is available on the platform.

**Why this priority**: A mandatory step with no exit would lock users out of the whole app. It must ship
together with the mandatory sign-in.

**Independent Test**: On the sign-in page, cancel the provider dialog, then repeat offline; confirm in each
case that the user sees an explanation and can still reach the app.

**Acceptance Scenarios**:

1. **Given** the sign-in page, **When** the user cancels the provider dialog, **Then** the page explains
   what happened and offers both "Retry" and "Continue without an account".
2. **Given** the sign-in page and no connectivity, **When** the user tries to sign in, **Then** the page
   states that a connection is needed, offers "Retry", and offers "Continue without an account".
3. **Given** a platform where no sign-in provider is available, **When** the flow reaches the last page,
   **Then** the page explains that no sign-in is available and offers "Continue without an account".

---

### User Story 3 - Replaying the tour from Settings (Priority: P2)

A user who is already using the app opens "Show welcome tour" from Settings. The tour behaves as it does
today: it does not include the sign-in page, and "Skip" stays available on every page.

**Why this priority**: Protects the existing behaviour for current users; it needs the flow to tell first
launch apart from a replay.

**Independent Test**: Open the tour from Settings and confirm Skip is visible on every page and the sign-in
page never appears.

**Acceptance Scenarios**:

1. **Given** the tour replayed from Settings, **When** the user pages through it, **Then** no sign-in page
   appears and "Skip" is shown on every page.
2. **Given** the tour replayed from Settings, **When** the user finishes or skips it, **Then** they return
   to where they came from, as today.

---

### User Story 4 - Existing cloud data on sign-in (Priority: P3)

A returning user (new device or reinstall) signs in on the welcome flow with an account that already has a
cloud backup.

**Why this priority**: Common for reinstalls, but the user can still restore later from Settings, so the
core flow works without it.

**Independent Test**: Sign in during first launch with an account that has a backup and observe what the
user is offered.

**Acceptance Scenarios**:

1. **Given** an account with an existing backup, **When** the user signs in on the welcome flow, **Then**
   no restore is started or offered; the page states that the backup can be restored from Settings → Account
   & backup, and "Get started" closes the flow.
2. **Given** an account with no backup, **When** the user signs in on the welcome flow, **Then** the flow
   completes without any restore mention.

---

### Edge Cases

- The app is killed or the user backgrounds it mid-sign-in: on return the sign-in page is in a consistent
  state (not stuck "in progress").
- The user goes back from the sign-in page: they return to the Reminders page; back from the first page
  behaves as it does today.
- The user signs in and then the app is closed before the flow is finished: on next launch they are not
  asked to sign in again (a signed-in user never reaches the first-launch flow).
- A second device with the same account: signing in again simply signs in; nothing is duplicated.
- Provider differences: Google on Android, Apple on iOS; the page shows only what the platform offers.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: On first launch, the welcome flow MUST end with a sign-in page placed after the Platforms and
  Reminders pages.
- **FR-002**: The sign-in page MUST offer the sign-in providers available on the current platform, with the
  same behaviour as sign-in in Settings → Account & backup.
- **FR-003**: On first launch the flow MUST NOT show a "Skip" action on any page. This deliberately replaces
  the earlier requirement (009, FR-004) of skipping from every page, for first launch only.
- **FR-004**: When the flow is replayed from Settings, the system MUST omit the sign-in page and MUST keep
  "Skip" available on every page.
- **FR-005**: The system MUST distinguish a first launch from a replay explicitly, not infer it from
  navigation state.
- **FR-006**: A successful sign-in MUST mark the welcome flow as seen at once. When the account has no
  backup, it MUST also close the flow. When it has one, the page first shows the restore reminder of FR-011
  and the flow closes on the user's "Get started".
- **FR-007**: The sign-in page MUST show an in-progress state while signing in and prevent concurrent
  attempts.
- **FR-008**: A cancelled or failed sign-in, being offline, or a platform without an available provider
  MUST NOT trap the user: the page explains the situation and offers "Retry" (when
  retrying can help) and an explained "Continue without an account" action. That action is available only
  after a sign-in attempt has failed, was cancelled, or cannot be made, never before.
- **FR-009**: Sign-in errors MUST be shown with the same user-facing wording as elsewhere in the app.
- **FR-010**: All text on the new page MUST be localised like the rest of the app.
- **FR-011**: Signing in on the welcome flow MUST NOT restore data automatically or prompt for a restore.
  When the account has a backup, the sign-in page MUST tell the user that it can be restored from
  Settings → Account & backup. When it has none, or whether it has one cannot be read, nothing about
  restoring is said.

### Key Entities

- **Welcome flow launch kind**: whether the flow was opened as the first-launch flow or as a replay from
  Settings; decides which pages are shown and whether Skip is available.
- **Account session**: the user's signed-in state, shared with Settings → Account & backup.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A new user can go from first launch to signed in and inside the app in under 2 minutes.
- **SC-002**: In 100% of first-launch runs, no "Skip" action is visible on any page; in 100% of replays
  it is visible on every page.
- **SC-003**: In every failure case listed (cancel, error, offline, no provider), the user can reach the
  app without reinstalling or clearing data.
- **SC-004**: The sign-in page never appears in a replay from Settings.
- **SC-005**: A user who signed in during first launch sees their account as signed in in Settings
  without any further action.

## Assumptions

- A user who is already signed in never reaches the first-launch flow, so no special handling is planned.
- The providers are the existing ones (Google on Android, Apple on iOS); no new provider is added.
- The Apple sign-in half has never run on a real device (known risk in `docs/tech-debt.md`); verifying it
  needs a Mac and a device.
- Existing users who completed the old flow are not shown the new page retroactively.
- No new module or dependency edge is expected: the account use cases are already available to the
  onboarding feature. The sign-in button currently lives in Settings and must be shared, which the plan
  will call out.
