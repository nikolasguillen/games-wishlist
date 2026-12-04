package com.nikolasguillen.questlog.feature.onboarding

import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.onboarding.mapper.buildOnboardingPages
import com.nikolasguillen.questlog.feature.onboarding.mapper.showsPrimaryAction
import com.nikolasguillen.questlog.feature.onboarding.mapper.toInfoUiModel
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingPage
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingUiState
import com.nikolasguillen.questlog.feature.onboarding.model.SignInStepState
import com.nikolasguillen.questlog.feature.onboarding.resources.Res
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_sign_in_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_signed_in_body
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_signed_in_restored
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers which pages a launch gets (the sign-in page only on a first launch with no account, the reminders page last)
 * and when the bottom bar offers Next on the sign-in page.
 */
class OnboardingPageUiMapperTest {

    private val tour = listOf(
        OnboardingPage.Discover,
        OnboardingPage.Lists,
        OnboardingPage.Radar,
        OnboardingPage.Platforms
    )

    @Test
    fun `a first launch with no account puts the sign-in page second`() {
        val pages = buildOnboardingPages(
            firstLaunch = true, offerSignIn = true, requiresRuntimePermission = false, canDeliver = false
        )

        assertEquals(listOf(OnboardingPage.Welcome, OnboardingPage.SignIn) + tour, pages)
    }

    @Test
    fun `the reminders page still comes last after the sign-in page`() {
        val pages = buildOnboardingPages(
            firstLaunch = true, offerSignIn = true, requiresRuntimePermission = true, canDeliver = false
        )

        assertEquals(
            listOf(OnboardingPage.Welcome, OnboardingPage.SignIn) + tour + OnboardingPage.Reminders,
            pages
        )
    }

    @Test
    fun `no sign-in page when the user is already signed in`() {
        val pages = buildOnboardingPages(
            firstLaunch = true, offerSignIn = false, requiresRuntimePermission = false, canDeliver = false
        )

        assertEquals(listOf(OnboardingPage.Welcome) + tour, pages)
    }

    @Test
    fun `a replay never gets the sign-in page`() {
        val pages = buildOnboardingPages(
            firstLaunch = false, offerSignIn = true, requiresRuntimePermission = true, canDeliver = false
        )

        assertEquals(listOf(OnboardingPage.Welcome) + tour + OnboardingPage.Reminders, pages)
    }

    @Test
    fun `the bar hides Next on the sign-in page until the user is signed in`() {
        val error = UiText.DynamicString("error")
        listOf(
            SignInStepState.Idle,
            SignInStepState.SigningIn,
            SignInStepState.Restoring,
            SignInStepState.SignInFailed(error),
            SignInStepState.RestoreFailed(error)
        ).forEach { step ->
            assertFalse(step.toString(), OnboardingUiState(signInStep = step).showsPrimaryAction(OnboardingPage.SignIn))
        }
        assertTrue(OnboardingUiState(signInStep = SignInStepState.SignedIn(restored = false)).showsPrimaryAction(OnboardingPage.SignIn))
    }

    @Test
    fun `the bar shows Next on every other page whatever the sign-in step`() {
        val busy = OnboardingUiState(signInStep = SignInStepState.Restoring)

        (tour + OnboardingPage.Welcome + OnboardingPage.Reminders).forEach { page ->
            assertTrue(page.toString(), busy.showsPrimaryAction(page))
        }
    }

    @Test
    fun `only a running sign-in or restore is busy`() {
        val error = UiText.DynamicString("error")

        assertTrue(SignInStepState.SigningIn.isBusy)
        assertTrue(SignInStepState.Restoring.isBusy)
        assertFalse(SignInStepState.Idle.isBusy)
        assertFalse(SignInStepState.SignInFailed(error).isBusy)
        assertFalse(SignInStepState.RestoreFailed(error).isBusy)
        assertFalse(SignInStepState.SignedIn(restored = true).isBusy)
    }

    @Test
    fun `signed in with no backup, the page says nothing about restoring`() {
        val page = SignInStepState.SignedIn(restored = false).toInfoUiModel()

        assertEquals(UiText.StringResource(Res.string.onboarding_signed_in_body), page.body)
    }

    @Test
    fun `signed in after a restore, the page says the data is back`() {
        val page = SignInStepState.SignedIn(restored = true).toInfoUiModel()

        assertEquals(UiText.StringResource(Res.string.onboarding_signed_in_restored), page.body)
    }

    @Test
    fun `before signing in, the page explains the backup`() {
        assertEquals(
            UiText.StringResource(Res.string.onboarding_sign_in_body),
            SignInStepState.Idle.toInfoUiModel().body
        )
    }
}
