package com.nikolasguillen.questlog.feature.onboarding

import com.nikolasguillen.questlog.feature.onboarding.mapper.buildOnboardingPages
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingPage
import org.junit.Assert.assertEquals
import org.junit.Test

/** Covers which pages a launch gets: the sign-in page only on a first launch with no account, the reminders page last. */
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
}
