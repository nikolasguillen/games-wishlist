package com.nikolasguillen.questlog.feature.onboarding.model

import androidx.compose.runtime.Immutable
import com.nikolasguillen.questlog.core.model.AuthProvider
import com.nikolasguillen.questlog.core.ui.model.PlatformPickerContentState

@Immutable
internal data class OnboardingUiState(
    val contentState: OnboardingContentState = OnboardingContentState.Loading,
    val platformPicker: PlatformPickerContentState = PlatformPickerContentState.Loading,
    /** The stored count, not the rendered one: a search query narrows the list but not the selection. */
    val selectedPlatformCount: Int = 0,
    val reminderStep: ReminderStepState = ReminderStepState.Undecided,
    /** Which provider the sign-in page offers on this platform. */
    val signInProvider: AuthProvider = AuthProvider.GOOGLE,
    val signInStep: SignInStepState = SignInStepState.Idle,
    /** False on a first launch: there is no Skip, and the sign-in page's "Continue without an account" is the way past it. */
    val canSkip: Boolean = true,
    /** The user chose "Continue without an account", or "Continue" after a failed restore. Records nothing. */
    val continuedPastSignIn: Boolean = false
) {
    /**
     * How many pages the pager holds, counted from the first. The pages after the sign-in page are left out until the
     * user is signed in or chose to continue without signing in, so a swipe cannot skip past it; a swipe back is always
     * possible. The bottom bar's indicator still counts every page of [OnboardingContentState.Ready].
     */
    val reachablePageCount: Int
        get() {
            val pages = (contentState as? OnboardingContentState.Ready)?.pages ?: return 0
            val signInIndex = pages.indexOf(OnboardingPage.SignIn)
            val signInPassed = continuedPastSignIn || signInStep is SignInStepState.SignedIn
            return if (signInIndex == -1 || signInPassed) pages.size else signInIndex + 1
        }
}
