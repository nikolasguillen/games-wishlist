package com.nikolasguillen.questlog.feature.onboarding.model

internal sealed interface OnboardingUiEvent {
    /**
     * What the device can do about notifications, reported once by the screen because only a composable
     * can read it. The ViewModel turns it into the page list.
     */
    data class NotificationFactsResolved(
        val requiresRuntimePermission: Boolean,
        val canDeliver: Boolean
    ) : OnboardingUiEvent

    /** A tap on a platform row. Saved immediately — the step has no confirm button. */
    data class PlatformToggled(val platformId: Int) : OnboardingUiEvent

    data object ClearPlatformQuery : OnboardingUiEvent

    /** "Retry" on the platforms step's empty state, re-syncing the platform catalogue. */
    data object RetryPlatformSync : OnboardingUiEvent

    /** "Allow notifications" on the reminders page. The system request is shown only as a result of this. */
    data object AllowNotificationsClicked : OnboardingUiEvent

    data object NotNowClicked : OnboardingUiEvent

    /** The outcome of the system permission request. */
    data class NotificationPermissionResult(val granted: Boolean) : OnboardingUiEvent

    /** Notifications can now (or can no longer) be delivered, e.g. after the user changed it in system settings. */
    data class PermissionStateChanged(val canDeliver: Boolean) : OnboardingUiEvent

    /** The provider button on the sign-in page, and also the retry after a sign-in failure. */
    data object SignInClicked : OnboardingUiEvent

    /**
     * "Continue without an account" on the sign-in page, and "Continue" after a failed restore. Lets the pager reach the
     * pages after the sign-in page. Not a Skip: the tour goes on and nothing is recorded.
     */
    data object ContinuePastSignInClicked : OnboardingUiEvent

    /** "Try again" after a failed restore. Re-runs the restore, not the sign-in. */
    data object RestoreRetryClicked : OnboardingUiEvent

    data object FinishClicked : OnboardingUiEvent

    /** Leaves the flow from any page of a replay. Counts as completing it. Ignored on a first launch, which has no Skip. */
    data object SkipClicked : OnboardingUiEvent
}
