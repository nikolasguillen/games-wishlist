package com.nikolasguillen.questlog.feature.onboarding.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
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
import com.nikolasguillen.questlog.core.ui.component.ProviderSignInButton
import com.nikolasguillen.questlog.core.ui.mapper.toSignInLabelUiText
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.onboarding.mapper.signInInfoUiModel
import com.nikolasguillen.questlog.feature.onboarding.model.SignInStepState
import com.nikolasguillen.questlog.feature.onboarding.resources.Res
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_restoring
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_signed_in
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_signed_in_restored
import org.jetbrains.compose.resources.stringResource

/**
 * The sign-in page of a first launch. Above, what the backup gives the user; below, what the step is doing: the
 * provider button, the restore in progress, the outcome, or why it failed.
 *
 * A sign-in to an account with no backup ends in [SignInStepState.SignedIn] with `restored = false`, and then the page
 * says only that the user is signed in: nothing about restoring, since there was nothing to restore (FR-007).
 */
@Composable
internal fun OnboardingSignInPage(
    signInStep: SignInStepState,
    signInProvider: AuthProvider,
    onSignInClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OnboardingInfoPage(page = signInInfoUiModel(), modifier = modifier) {
        // The status changes without the user moving focus, so a screen reader announces it.
        Column(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large)
        ) {
            when (signInStep) {
                SignInStepState.Idle, SignInStepState.SigningIn -> SignInButton(
                    signInProvider = signInProvider,
                    loading = signInStep == SignInStepState.SigningIn,
                    onClick = onSignInClick
                )

                SignInStepState.Restoring -> {
                    CircularProgressIndicator(modifier = Modifier.size(MaterialTheme.spacing.doubleLarge))
                    StatusText(text = stringResource(Res.string.onboarding_restoring))
                }

                is SignInStepState.SignInFailed -> {
                    StatusText(text = signInStep.message.asString(), isError = true)
                    SignInButton(signInProvider = signInProvider, loading = false, onClick = onSignInClick)
                }

                is SignInStepState.RestoreFailed -> StatusText(text = signInStep.message.asString(), isError = true)

                is SignInStepState.SignedIn -> {
                    StatusText(text = stringResource(Res.string.onboarding_signed_in))
                    if (signInStep.restored) {
                        StatusText(text = stringResource(Res.string.onboarding_signed_in_restored))
                    }
                }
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
private fun StatusText(text: String, isError: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
    )
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageIdlePreview() {
    QuestLogTheme {
        OnboardingSignInPage(SignInStepState.Idle, AuthProvider.GOOGLE, onSignInClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageSigningInPreview() {
    QuestLogTheme {
        OnboardingSignInPage(SignInStepState.SigningIn, AuthProvider.APPLE, onSignInClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageRestoringPreview() {
    QuestLogTheme {
        OnboardingSignInPage(SignInStepState.Restoring, AuthProvider.GOOGLE, onSignInClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageSignedInRestoredPreview() {
    QuestLogTheme {
        OnboardingSignInPage(SignInStepState.SignedIn(restored = true), AuthProvider.GOOGLE, onSignInClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageSignedInNoBackupPreview() {
    QuestLogTheme {
        OnboardingSignInPage(SignInStepState.SignedIn(restored = false), AuthProvider.GOOGLE, onSignInClick = {})
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingSignInPageSignInFailedPreview() {
    QuestLogTheme {
        OnboardingSignInPage(
            SignInStepState.SignInFailed(UiText.DynamicString("No connection. Check your network and try again.")),
            AuthProvider.GOOGLE,
            onSignInClick = {}
        )
    }
}
