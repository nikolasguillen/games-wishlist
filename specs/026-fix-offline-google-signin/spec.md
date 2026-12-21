# Feature Specification: Report "No Connection" When the Network Drops During a Google Sign-in

**Feature Branch**: `026-fix-offline-google-signin`

**Created**: 2026-12-21

**Status**: Draft

**Input**: User description: "Fix the bug in docs/backlog.md: losing the network during a Google sign-in reports an
unexpected error instead of no connection. Steps: signed out, open Settings → Account & backup, tap Continue with
Google, pick the account in the Google sheet, about 0.4 s later turn off Wi-Fi and turn on airplane mode. Expected: the
sign-in dialog gives the no-connection message. Actual: it says 'An unexpected error occurred. Please try again.' Seen
on Android (Pixel 10 Pro, Android 17) while running the spec 025 quickstart; it comes from the spec 016 sign-in, not
from the restore that follows it."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Losing the connection while signing in tells me it was the connection (Priority: P1)

A signed-out user opens Settings → Account & backup, taps **Continue with Google** and picks their account in the
Google sheet. Before the sign-in finishes, the device loses its network (Wi-Fi drops, airplane mode is switched on, a
tunnel, a dead spot). The sign-in cannot complete, and the dialog tells the user that there is **no connection**, the
same message every other cloud action in the app gives when the network is missing. The user stays signed out, nothing
on the device changes, and once the connection is back they can tap Continue with Google again and sign in.

**Why this priority**: This is the whole bug. "An unexpected error occurred" tells the user nothing they can act on and
suggests the app is broken, when the fix is simply to get back online. The no-connection message is the one that points
at the real cause and the real remedy.

**Independent Test**: Signed out, tap Continue with Google, pick an account, and within a second switch on airplane
mode. Confirm the dialog shows the no-connection message, not the unexpected-error one. Switch airplane mode off, tap
Continue with Google again, and confirm the sign-in completes.

**Acceptance Scenarios**:

1. **Given** a signed-out user who has picked a Google account, **When** the device loses its network before the
   sign-in finishes, **Then** the dialog shows the same no-connection message the app uses for other cloud actions, and
   not "An unexpected error occurred. Please try again."
2. **Given** the sign-in has failed for lack of a connection, **When** the user looks at Account & backup, **Then** they
   are still signed out, with no half-signed-in state and no change to their games, lists or settings.
3. **Given** the sign-in has failed for lack of a connection, **When** the connection returns and the user taps
   Continue with Google again, **Then** the sign-in completes as it would have the first time (including the restore
   or choice that follows it, as specified in spec 025).
4. **Given** the network drops at any moment of the sign-in after the account is picked (while the app is obtaining
   the account's credentials, or while it is verifying them with the account service), **Then** the user sees the
   no-connection message in each case, not only at one of those moments.

---

### User Story 2 - Real failures that are not the network keep their own messages (Priority: P1)

A sign-in that fails for a reason other than the network must not start saying "no connection" just because the
connection case is now handled. Closing the Google sheet is still a quiet cancel; a device with no Google account still
says there is no account; a sign-in that fails for any other reason still shows the generic unexpected-error message,
so a real fault is not disguised as a connectivity problem.

**Why this priority**: Fixing one message by widening it would trade one wrong message for another. The no-connection
message is only truthful when the network is what failed.

**Independent Test**: With the network on, (a) close the Google sheet without picking an account, (b) sign in on a
device with no Google account, and confirm each gives the same result as today. Confirm that a failure that is neither
connectivity, cancel nor missing account still gives the unexpected-error message.

**Acceptance Scenarios**:

1. **Given** the network is available, **When** the user closes the Google sheet without choosing an account, **Then**
   the sign-in ends quietly as a cancel, with no error message, as today.
2. **Given** the network is available and the device has no Google account, **When** the user taps Continue with
   Google, **Then** the screen says no Google account is available, as today.
3. **Given** the network is available, **When** the sign-in fails for a reason that is not the network, a cancel or a
   missing account, **Then** the generic unexpected-error message is shown, as today.

---

### Edge Cases

- **The network is already off when the user taps Continue with Google.** The user must not be told "unexpected error"
  either: whichever step of the sign-in notices the missing connection, the result is the no-connection message. If the
  Google sheet itself cannot open without a network, that is the platform's own screen and outside this app's control;
  what the app reports after it must still be accurate.
- **The network returns by itself a moment after the failure.** The dialog still shows the failure it reported, and the
  user retries by hand; the sign-in is not retried silently.
- **The connection is lost before the account is picked** (the Google sheet is open, nothing chosen yet). Unchanged: the
  user either picks an account, which then fails as in Story 1, or closes the sheet, which is a cancel.
- **The connection is lost during the restore or the choice that follows a successful sign-in.** Out of scope: that is
  spec 025's flow and already reports no connection; this fix concerns only the sign-in step that precedes it.
- **A very slow or flaky connection that is technically up.** Not the case this fix targets; the sign-in may time out or
  fail like any other, and only a failure that really is a missing connection is reported as one.
- **iOS and the Apple sign-in.** The platform's sign-in is a different mechanism and was not observed to have this bug.
  It is checked, not assumed (see Assumptions).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: When the device has no network connection at any point of a Google sign-in after the user has picked an
  account, the app MUST report the no-connection message, the same one it shows for other cloud actions that fail for
  lack of a connection.
- **FR-002**: A sign-in that fails for lack of a connection MUST leave the user signed out and MUST NOT change any local
  data (games, lists, settings, backup status).
- **FR-003**: After such a failure, the user MUST be able to start the sign-in again with no extra step, and a retry
  made with a working connection MUST complete normally.
- **FR-004**: A sign-in that is cancelled by the user (closing the Google sheet, leaving the app) MUST keep ending as a
  quiet cancel, with no error message.
- **FR-005**: A sign-in on a device with no Google account MUST keep reporting that no account is available.
- **FR-006**: A sign-in that fails for a reason that is not the network, a cancel or a missing account MUST keep
  reporting the generic unexpected-error message; the app MUST NOT report no-connection for a failure that is not
  caused by the network.
- **FR-007**: The no-connection and unexpected-error outcomes of a sign-in MUST be covered by automated tests that run
  without a device or a network, so the distinction between them cannot silently regress.

### Key Entities

- **Sign-in attempt**: one tap on Continue with Google, from the account sheet to a signed-in or failed result. Its
  possible outcomes are: signed in, cancelled, no account, no connection, unexpected error.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: In 10 out of 10 attempts that lose the network between picking the account and the end of the sign-in,
  at different moments within that window, the user sees the no-connection message and never the unexpected-error one.
- **SC-002**: After a no-connection failure, the user is still signed out and a retry with the network back signs them
  in on the first try in 10 out of 10 attempts, with no restart of the app.
- **SC-003**: The three non-network outcomes (cancel, no account, unexpected error) behave exactly as before the fix,
  verified by a check of each.
- **SC-004**: A user who loses the connection mid-sign-in can tell from the message alone, without retrying, that the
  connection is the cause.

## Assumptions

- The bug was seen only on Android with the Google sign-in, on one device (Pixel 10 Pro, Android 17), and no log was
  captured. The expectation is that the failing step is the one that obtains the account's credentials on the device,
  where every failure other than a cancel or a missing account is currently reported as an unexpected error. This is
  unverified; confirming where the failure really originates, and that the fix covers every step that can fail for lack
  of a connection, is part of the work.
- The existing no-connection message is reused as is; no new text, no new dialog and no new screen.
- The sign-in step that talks to the account service already reports no connection correctly; this fix does not change
  it, and a regression check is enough.
- The Apple sign-in on iOS is out of scope for the change itself. It is checked for the same symptom when a Mac is at
  hand, and a bug found there is noted in `docs/backlog.md` rather than fixed here.
- The desktop app signs in through a different path and is out of scope.
- No change to the restore, the choice dialog or the automatic backup (spec 025 and spec 024); only the sign-in step
  that precedes them.
- Once the fix is done, the matching entry is deleted from `docs/backlog.md`, per the file's own rule.
