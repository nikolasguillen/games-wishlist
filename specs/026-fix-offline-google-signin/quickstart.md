# Quickstart: Verify the Offline Google Sign-in Fix

## 1. Build and tests (Windows: `.\gradlew.bat`, macOS: `./gradlew`)

```bash
./gradlew :core:cloud:compileAndroidMain --console=plain -q
./gradlew :core:cloud:testAndroidHostTest --console=plain -q   # ConnectivityFallbackTest + FirebaseErrorClassifierTest
./gradlew test                                                  # every module's host tests, KoinGraphTest included
./gradlew :androidApp:assembleDebug
```

Expected: all green. `ConnectivityFallbackTest` covers every row of the table in
[contracts/signin-failure-classification.md](contracts/signin-failure-classification.md).

## 2. The bug's own steps (Android device, signed out, Wi-Fi on)

1. Optional, to record the real exception (R1): `adb logcat -c`, then keep `adb logcat | grep -iE "credential|signin|auth"`
   running.
2. Settings → Account & backup → **Continue with Google**.
3. Pick the account in the Google sheet. About 0.4 s later turn off Wi-Fi and turn on airplane mode.

**Expected**: the dialog shows "No internet connection. Check your network and try again." (`error_no_network`), never
"An unexpected error occurred". Account & backup still shows the signed-out state. Repeat ten times at slightly different
moments after the pick (SC-001).

4. Turn airplane mode off, wait for Wi-Fi, tap **Continue with Google** again and pick the account.

**Expected**: the sign-in completes and spec 025's restore or choice follows, with no app restart (SC-002).

## 3. Network already off before the tap (R6)

Airplane mode on, signed out, tap **Continue with Google**.

**Expected**: either the no-connection message, or the platform sheet cannot proceed and closing it is a quiet cancel.
**Record** what happens. If the app says "No Google account is available" while an account is on the device, add a
backlog entry; do not change `NoAccount` in this feature.

## 4. Non-network outcomes are unchanged (Story 2, SC-003)

- Online, open the Google sheet and close it without picking: quiet cancel, no dialog error.
- Online, on an emulator or device with no Google account: the no-account message (`error_no_account_available`).
- Online, a normal sign-in: succeeds as before.

## 5. Reauthentication (R7)

Signed in, start the account deletion from Account & backup. It begins with a fresh Google sign-in
(`DeleteAccountUseCase` → `reauthenticate`). Pick the account and turn on airplane mode right after.

**Expected**: the no-connection message, and the account is not deleted.

## 6. iOS (Mac only, check, do not fix)

On the simulator or a device: signed out, Sign in with Apple, turn off the network right after confirming.

**Record** the message. If it is the unexpected-error one, add an iOS entry to `docs/backlog.md`. This feature does not
change iOS.

## 7. Close-out

Delete the "Losing the network during a Google sign-in…" entry from `docs/backlog.md` in the same commit that lands the
verified fix.
