package com.nikolasguillen.questlog.feature.onboarding.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogPreviews
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogTheme
import com.nikolasguillen.questlog.core.designsystem.theme.spacing
import com.nikolasguillen.questlog.core.model.AuthProvider
import com.nikolasguillen.questlog.core.ui.component.CustomTextButton
import com.nikolasguillen.questlog.core.ui.component.ProviderSignInButton
import com.nikolasguillen.questlog.core.ui.mapper.toSignInLabelUiText
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.onboarding.mapper.toInfoUiModel
import com.nikolasguillen.questlog.feature.onboarding.model.SignInStepState
import com.nikolasguillen.questlog.feature.onboarding.resources.Res
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_continue
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_continue_without_account
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_restore_failed_later
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_restoring
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_try_again
import org.jetbrains.compose.resources.stringResource

/**
 * The sign-in page of a first launch. The headline and body come from [SignInStepState.toInfoUiModel]: what the backup
 * gives the user, then, once signed in, the outcome (with nothing about restoring when there was no backup, FR-007).
 * Below them, what the step is doing: the provider button, the restore in progress, or why it failed.
 *
 * The page is never a dead end: while nothing runs it always offers a way on, "Continue without an account" before a
 * sign-in and "Continue" after a failed restore. Both only move to the next page and record nothing.
 *
 * @param onContinueClick moves to the next page. Not a Skip: the tour goes on.
 * @param onRestoreRetryClick "Try again" after a failed restore, which re-runs the restore and not the sign-in.
 */
@Composable
internal fun OnboardingSignInPage(
    signInStep: SignInStepState,
    signInProvider: AuthProvider,
    onSignInClick: () -> Unit,
    onContinueClick: () -> Unit,
    onRestoreRetryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OnboardingInfoPage(page = signInStep.toInfoUiModel(), modifier = modifier) {
        // The status changes without the user moving focus, so a screen reader announces it.
        Column(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large)
        ) {
            when (signInStep) {
                SignInStepState.Idle -> {
                    SignInButton(
                        signInProvider = signInProvider,
                        loading = false,
                        onClick = onSignInClick
                    )
                    ExitButton(
                        text = stringResource(Res.string.onboarding_continue_without_account),
                        onClick = onContinueClick
                    )
                }

                SignInStepState.SigningIn -> SignInButton(
                    signInProvider = signInProvider,
                    loading = true,
                    onClick = onSignInClick
                )

                SignInStepState.Restoring -> {
                    CircularProgressIndicator(modifier = Modifier.size(MaterialTheme.spacing.doubleLarge))
                    StatusText(text = stringResource(Res.string.onboarding_restoring))
                }

                is SignInStepState.SignInFailed -> {
                    StatusText(text = signInStep.message.asString(), isError = true)
                    SignInButton(
                        signInProvider = signInProvider,
                        loading = false,
                        onClick = onSignInClick
                    )
                    ExitButton(
                        text = stringResource(Res.string.onboarding_continue_without_account),
                        onClick = onContinueClick
                    )
                }

                is SignInStepState.RestoreFailed -> {
                    StatusText(text = signInStep.message.asString(), isError = true)
                    StatusText(text = stringResource(Res.string.onboarding_restore_failed_later))
                    Button(onClick = onRestoreRetryClick, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(Res.string.onboarding_try_again))
                    }
                    ExitButton(
                        text = stringResource(Res.string.onboarding_continue),
                        onClick = onContinueClick
                    )
                }

                // The headline and body say it all; the bar's Next is the way on.
                is SignInStepState.SignedIn -> Unit
            }
        }
    }
}

@Composable
private fun SignInButton(signInProvider: AuthProvider, loading: Boolean, onClick: () -> Unit) {
    ProviderSignInButton(
        label = signInProvider.toSignInLabelUiText().asString(),
        loading = loading,
        // Disabled while it runs, so a second tap cannot start a second sign-in.
        enabled = !loading,
        onClick = onClick
    )
}

@Composable
private fun ExitButton(text: String, onClick: () -> Unit) {
    CustomTextButton(onClick = onClick) {
        Text(text = text)
    }
}

@Composable
private fun StatusText(text: String, isError: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
    )
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageIdlePreview() {
    QuestLogTheme {
        OnboardingSignInPage(
            SignInStepState.Idle,
            AuthProvider.GOOGLE,
            onSignInClick = {},
            onContinueClick = {},
            onRestoreRetryClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageSigningInPreview() {
    QuestLogTheme {
        OnboardingSignInPage(
            SignInStepState.SigningIn,
            AuthProvider.APPLE,
            onSignInClick = {},
            onContinueClick = {},
            onRestoreRetryClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageRestoringPreview() {
    QuestLogTheme {
        OnboardingSignInPage(
            SignInStepState.Restoring,
            AuthProvider.GOOGLE,
            onSignInClick = {},
            onContinueClick = {},
            onRestoreRetryClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageSignedInRestoredPreview() {
    QuestLogTheme {
        OnboardingSignInPage(
            SignInStepState.SignedIn(restored = true),
            AuthProvider.GOOGLE,
            onSignInClick = {},
            onContinueClick = {},
            onRestoreRetryClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageSignedInNoBackupPreview() {
    QuestLogTheme {
        OnboardingSignInPage(
            SignInStepState.SignedIn(restored = false),
            AuthProvider.GOOGLE,
            onSignInClick = {},
            onContinueClick = {},
            onRestoreRetryClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageSignInFailedPreview() {
    QuestLogTheme {
        OnboardingSignInPage(
            SignInStepState.SignInFailed(UiText.DynamicString("No connection. Check your network and try again.")),
            AuthProvider.GOOGLE,
            onSignInClick = {},
            onContinueClick = {},
            onRestoreRetryClick = {}
        )
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageRestoreFailedPreview() {
    QuestLogTheme {
        OnboardingSignInPage(
            SignInStepState.RestoreFailed(UiText.DynamicString("The backup could not be read.")),
            AuthProvider.GOOGLE,
            onSignInClick = {},
            onContinueClick = {},
            onRestoreRetryClick = {}
        )
    }
}
