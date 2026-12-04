package com.nikolasguillen.questlog.feature.onboarding.mapper

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Search
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingInfoPageUiModel
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingPage
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingUiState
import com.nikolasguillen.questlog.feature.onboarding.model.ReminderStepState
import com.nikolasguillen.questlog.feature.onboarding.model.SignInStepState
import com.nikolasguillen.questlog.feature.onboarding.resources.Res
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_discover_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_discover_headline
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_lists_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_lists_headline
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_radar_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_radar_headline
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_reminders_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_reminders_declined_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_reminders_declined_headline
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_reminders_granted_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_reminders_granted_headline
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_reminders_headline
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_sign_in_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_sign_in_headline
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_signed_in
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_signed_in_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_signed_in_restored
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_welcome_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_welcome_headline

/**
 * The pages this launch shows, in order.
 *
 * The sign-in page is second, and only on a first launch where [offerSignIn] says there is no account yet: a replay
 * from Settings never shows it, and neither does a launch that is already signed in.
 *
 * The reminders page is last, and only when asking could change something: the device has a runtime
 * notification permission, and notifications cannot be delivered yet.
 */
internal fun buildOnboardingPages(
    firstLaunch: Boolean,
    offerSignIn: Boolean,
    requiresRuntimePermission: Boolean,
    canDeliver: Boolean
): List<OnboardingPage> = buildList {
    add(OnboardingPage.Welcome)
    if (firstLaunch && offerSignIn) add(OnboardingPage.SignIn)
    add(OnboardingPage.Discover)
    add(OnboardingPage.Lists)
    add(OnboardingPage.Radar)
    add(OnboardingPage.Platforms)
    if (requiresRuntimePermission && !canDeliver) add(OnboardingPage.Reminders)
}

/** The informational content of [this], or `null` for a page that is not purely informational. */
internal fun OnboardingPage.toInfoUiModel(): OnboardingInfoPageUiModel? = when (this) {
    OnboardingPage.Welcome -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_welcome_headline),
        body = UiText.StringResource(Res.string.onboarding_welcome_body),
        icon = null
    )

    OnboardingPage.Discover -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_discover_headline),
        body = UiText.StringResource(Res.string.onboarding_discover_body),
        icon = Icons.Default.Search
    )

    OnboardingPage.Lists -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_lists_headline),
        body = UiText.StringResource(Res.string.onboarding_lists_body),
        icon = Icons.Default.Bookmarks
    )

    OnboardingPage.Radar -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_radar_headline),
        body = UiText.StringResource(Res.string.onboarding_radar_body),
        icon = Icons.Default.CalendarMonth
    )

    // Its content depends on the step, so it is built by SignInStepState.toInfoUiModel().
    OnboardingPage.SignIn -> null

    OnboardingPage.Platforms -> null

    // Its content depends on the step, so it is built by ReminderStepState.toInfoUiModel().
    OnboardingPage.Reminders -> null
}

/**
 * Whether the bottom bar shows Next / "Get started" on [page]. The sign-in page has its own ways forward, so the bar's
 * button appears there only once the user is signed in.
 */
internal fun OnboardingUiState.showsPrimaryAction(page: OnboardingPage): Boolean =
    page != OnboardingPage.SignIn || signInStep is SignInStepState.SignedIn

/**
 * The headline and body of the sign-in page for each state of its step; the page draws the buttons and status below.
 *
 * Until the user is signed in it explains what the backup gives. Once signed in it says so, and mentions the restore
 * only when one happened: an account with no backup must not read anything about restoring (FR-007).
 */
internal fun SignInStepState.toInfoUiModel(): OnboardingInfoPageUiModel = when (this) {
    is SignInStepState.SignedIn -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_signed_in),
        body = UiText.StringResource(
            if (restored) Res.string.onboarding_signed_in_restored else Res.string.onboarding_signed_in_body
        ),
        icon = Icons.Default.CloudDone
    )

    SignInStepState.Idle,
    SignInStepState.SigningIn,
    SignInStepState.Restoring,
    is SignInStepState.SignInFailed,
    is SignInStepState.RestoreFailed -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_sign_in_headline),
        body = UiText.StringResource(Res.string.onboarding_sign_in_body),
        icon = Icons.Default.CloudSync
    )
}

/** What the reminders page shows for each state of its step. */
internal fun ReminderStepState.toInfoUiModel(): OnboardingInfoPageUiModel = when (this) {
    ReminderStepState.Undecided -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_reminders_headline),
        body = UiText.StringResource(Res.string.onboarding_reminders_body),
        icon = Icons.Default.Notifications
    )

    ReminderStepState.Granted -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_reminders_granted_headline),
        body = UiText.StringResource(Res.string.onboarding_reminders_granted_body),
        icon = Icons.Default.NotificationsActive
    )

    ReminderStepState.Declined -> OnboardingInfoPageUiModel(
        headline = UiText.StringResource(Res.string.onboarding_reminders_declined_headline),
        body = UiText.StringResource(Res.string.onboarding_reminders_declined_body),
        icon = Icons.Default.NotificationsOff
    )
}
