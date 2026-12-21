# Data Model: Report "No Connection" When the Network Drops During a Google Sign-in

No persisted data changes: no Room entity, DataStore key, backup document or Firestore rule. The only "model" is the
set of outcomes a sign-in attempt can end in, and how each one travels to the screen. None of these types is new.

## Sign-in attempt outcomes (Android, Google)

| Outcome | Thrown by `:core:cloud` | `RepositoryError` (`:core:data`) | Text (`:core:ui`) | Changed by this fix |
|---|---|---|---|---|
| Signed in | (returns a `CloudUser`) | (success) | (spec 025's result) | No |
| Cancelled | `CloudException.SignInCancelled` | `SignInCancelled` | none (quiet) | No |
| No Google account | `CloudException.NoAccount` | `NoAccountAvailable` | `error_no_account_available` | No |
| No connection | `CloudException.Connectivity` | `NoNetwork` | `error_no_network` | **Yes**: now also reached when an unclassified failure happens while the device is offline |
| Timed out | `CloudException.Timeout` | `RequestTimeout` | its existing text | No |
| Account collision / already linked | `CredentialCollision`, `CredentialAlreadyLinked` | their existing errors | their existing text | No |
| Unexpected error | `CloudException.Unknown`, or an unclassified exception | `Unknown` | `error_unknown` | **Yes**: now only when the device is online at the time of the failure |

## Classification order on a failure

```text
failure in signIn / reauthenticate (either step)
  │
  ├─ CancellationException ──────────────────────────► rethrown, never classified
  │
  ├─ step 1: GetCredentialCancellationException ─────► SignInCancelled
  ├─ step 1: NoCredentialException ──────────────────► NoAccount
  ├─ step 1: any other GetCredentialException ───────► Unknown           ┐
  ├─ step 2: Firebase failure ── toCloudException() ─► classified type,  │ "unexplained"
  │                                                    or unclassified   ┘
  │
  └─ offline fallback (new): unexplained AND device offline ─► Connectivity (cause = original)
                             anything else ──────────────────► unchanged
```

## State transitions

The sign-in has no persisted state of its own. A failed attempt, of any outcome, leaves the user signed out (no Firebase
user is created when either step fails) and changes no local data. FR-002 is therefore met by the existing flow, and the
fix only changes which error is reported.
