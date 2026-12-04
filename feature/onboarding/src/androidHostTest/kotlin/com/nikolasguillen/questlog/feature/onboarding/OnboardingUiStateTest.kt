package com.nikolasguillen.questlog.feature.onboarding

import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingContentState
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingPage
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingUiState
import com.nikolasguillen.questlog.feature.onboarding.model.SignInStepState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Covers how many pages the pager may hold: everything up to the sign-in page until the user is signed in or chose to
 * continue without an account, so a swipe cannot skip past it, and every page otherwise.
 */
class OnboardingUiStateTest {

    private val firstLaunchPages = listOf(
        OnboardingPage.Welcome,
        OnboardingPage.SignIn,
        OnboardingPage.Discover,
        OnboardingPage.Lists,
        OnboardingPage.Radar,
        OnboardingPage.Platforms
    )
    private val replayPages = firstLaunchPages - OnboardingPage.SignIn
    private val error = UiText.DynamicString("error")

    private fun firstLaunch(step: SignInStepState, continued: Boolean = false) = OnboardingUiState(
        contentState = OnboardingContentState.Ready(firstLaunchPages),
        signInStep = step,
        continuedPastSignIn = continued
    )

    @Test
    fun `no page is reachable while the page list is loading`() {
        assertEquals(0, OnboardingUiState().reachablePageCount)
    }

    @Test
    fun `the pager stops at the sign-in page until it is passed`() {
        listOf(
            SignInStepState.Idle,
            SignInStepState.SigningIn,
            SignInStepState.Restoring,
            SignInStepState.SignInFailed(error),
            SignInStepState.RestoreFailed(error)
        ).forEach { step ->
            assertEquals(step.toString(), 2, firstLaunch(step).reachablePageCount)
        }
    }

    @Test
    fun `signing in opens every page`() {
        assertEquals(firstLaunchPages.size, firstLaunch(SignInStepState.SignedIn(restored = false)).reachablePageCount)
    }

    @Test
    fun `continuing without an account opens every page`() {
        assertEquals(firstLaunchPages.size, firstLaunch(SignInStepState.Idle, continued = true).reachablePageCount)
        assertEquals(firstLaunchPages.size, firstLaunch(SignInStepState.RestoreFailed(error), continued = true).reachablePageCount)
    }

    @Test
    fun `a flow without a sign-in page holds every page`() {
        val state = OnboardingUiState(contentState = OnboardingContentState.Ready(replayPages))

        assertEquals(replayPages.size, state.reachablePageCount)
    }
}
