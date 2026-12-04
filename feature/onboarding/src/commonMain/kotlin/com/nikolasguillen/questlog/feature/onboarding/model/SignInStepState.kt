package com.nikolasguillen.questlog.feature.onboarding.model

import androidx.compose.runtime.Immutable
import com.nikolasguillen.questlog.core.ui.model.UiText

/** Where the sign-in page of the welcome flow is: from the untouched page to a finished sign-in and restore. */
@Immutable
internal sealed interface SignInStepState {

    /** A sign-in or a restore is running: the page must not be left, and no second one may start, until it ends. */
    val isBusy: Boolean get() = this is SigningIn || this is Restoring

    /** Nothing started yet. The page explains the backup and offers the provider button. */
    data object Idle : SignInStepState

    /** The provider's sign-in is running. Back and swipe are off until it ends. */
    data object SigningIn : SignInStepState

    /** Signed in, and the backup is being read and restored. Back and swipe are off until it ends. */
    data object Restoring : SignInStepState

    /** The sign-in did not complete (cancelled, offline, rejected). [message] says why; the user can retry or move on. */
    data class SignInFailed(val message: UiText) : SignInStepState

    /** Signed in, but the backup could not be read or restored. The device data is untouched. */
    data class RestoreFailed(val message: UiText) : SignInStepState

    /** Signed in. [restored] is true only when a backup existed and was restored; with no backup nothing is said about it. */
    data class SignedIn(val restored: Boolean) : SignInStepState
}
