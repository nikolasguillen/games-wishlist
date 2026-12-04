package com.nikolasguillen.questlog.feature.onboarding

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import com.nikolasguillen.questlog.core.domain.usecase.account.GetSignInProviderUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.ObserveAccountUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.SignInUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.GetBackupInfoUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.RestoreBackupUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetKnownPlatformsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.GetSelectedPlatformIdsUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.SyncPlatformCatalogUseCase
import com.nikolasguillen.questlog.core.domain.usecase.discover.ToggleOwnedPlatformUseCase
import com.nikolasguillen.questlog.core.domain.usecase.settings.CompleteOnboardingUseCase
import com.nikolasguillen.questlog.core.model.Account
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.AuthProvider
import com.nikolasguillen.questlog.core.model.BackupInfo
import com.nikolasguillen.questlog.core.model.Platform
import com.nikolasguillen.questlog.core.model.RepositoryError
import com.nikolasguillen.questlog.core.ui.mapper.toUiText
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.core.ui.model.PlatformPickerContentState
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingContentState
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingPage
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingUiEffect
import com.nikolasguillen.questlog.feature.onboarding.model.OnboardingUiEvent
import com.nikolasguillen.questlog.feature.onboarding.model.ReminderStepState
import com.nikolasguillen.questlog.feature.onboarding.model.SignInStepState
import com.nikolasguillen.questlog.feature.onboarding.resources.Res
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_sign_in_cancelled
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Covers the welcome flow's ViewModel: the page list it builds from the device facts the screen reports,
 * and finishing the flow — which must record completion exactly once however many times the user taps.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val completeOnboardingUseCase = mockk<CompleteOnboardingUseCase>()
    private val getKnownPlatformsUseCase = mockk<GetKnownPlatformsUseCase>()
    private val getSelectedPlatformIdsUseCase = mockk<GetSelectedPlatformIdsUseCase>()
    private val toggleOwnedPlatformUseCase = mockk<ToggleOwnedPlatformUseCase>()
    private val syncPlatformCatalogUseCase = mockk<SyncPlatformCatalogUseCase>()
    private val observeAccountUseCase = mockk<ObserveAccountUseCase>()
    private val signInUseCase = mockk<SignInUseCase>()
    private val getSignInProviderUseCase = mockk<GetSignInProviderUseCase>()
    private val getBackupInfoUseCase = mockk<GetBackupInfoUseCase>()
    private val restoreBackupUseCase = mockk<RestoreBackupUseCase>()

    private val account = Account(id = "uid-1", email = "ada@example.com", providers = setOf(AuthProvider.GOOGLE))
    private val backupInfo = BackupInfo(
        createdAt = kotlin.time.Instant.fromEpochMilliseconds(1_750_000_000_000L), listCount = 2, gameCount = 5
    )

    // Stands in for the `owned_platforms` table, as in OwnedPlatformsViewModelTest.
    private val storedSelection = MutableStateFlow<Set<Int>>(emptySet())

    private val switch = Platform(id = 130, name = "Nintendo Switch", abbreviation = "Switch")
    private val pc = Platform(id = 6, name = "PC (Microsoft Windows)", abbreviation = "PC")
    private val ps5 = Platform(id = 167, name = "PlayStation 5", abbreviation = "PS5")
    private val catalogue = listOf(switch, pc, ps5)

    private val pagesWithoutReminders = listOf(
        OnboardingPage.Welcome,
        OnboardingPage.Discover,
        OnboardingPage.Lists,
        OnboardingPage.Radar,
        OnboardingPage.Platforms
    )

    // What a first launch with no account shows: the same tour with the sign-in page second.
    private val pagesWithSignIn = listOf(OnboardingPage.Welcome, OnboardingPage.SignIn) + pagesWithoutReminders.drop(1)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { completeOnboardingUseCase() } just Runs
        every { getKnownPlatformsUseCase() } returns flowOf(catalogue)
        every { getSelectedPlatformIdsUseCase() } returns storedSelection
        coEvery { toggleOwnedPlatformUseCase(any()) } answers {
            val platformId = firstArg<Int>()
            val current = storedSelection.value
            storedSelection.value = if (platformId in current) current - platformId else current + platformId
        }
        coEvery { syncPlatformCatalogUseCase() } returns AppResult.success(Unit)
        every { observeAccountUseCase() } returns flowOf(null)
        every { getSignInProviderUseCase() } returns AuthProvider.GOOGLE
        coEvery { signInUseCase(any()) } returns AppResult.success(account)
        coEvery { getBackupInfoUseCase() } returns AppResult.success(null)
        coEvery { restoreBackupUseCase() } returns AppResult.success(backupInfo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(firstLaunch: Boolean = true) = OnboardingViewModel(
        firstLaunch = firstLaunch,
        getKnownPlatformsUseCase = getKnownPlatformsUseCase,
        getSelectedPlatformIdsUseCase = getSelectedPlatformIdsUseCase,
        toggleOwnedPlatformUseCase = toggleOwnedPlatformUseCase,
        syncPlatformCatalogUseCase = syncPlatformCatalogUseCase,
        completeOnboardingUseCase = completeOnboardingUseCase,
        observeAccountUseCase = observeAccountUseCase,
        signInUseCase = signInUseCase,
        getSignInProviderUseCase = getSignInProviderUseCase,
        getBackupInfoUseCase = getBackupInfoUseCase,
        restoreBackupUseCase = restoreBackupUseCase
    )

    private fun OnboardingViewModel.platformNames(): List<String> =
        (uiState.value.platformPicker as PlatformPickerContentState.Success).platforms.map { it.name }

    private fun OnboardingViewModel.resolveFacts(
        requiresRuntimePermission: Boolean = true,
        canDeliver: Boolean = false
    ) {
        onEvent(OnboardingUiEvent.NotificationFactsResolved(requiresRuntimePermission, canDeliver))
    }

    @Test
    fun `the content state starts Loading`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        assertEquals(OnboardingContentState.Loading, viewModel.uiState.value.contentState)
    }

    @Test
    fun `resolving the device facts builds the tour and the platforms step`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.resolveFacts(requiresRuntimePermission = false)
        advanceUntilIdle()

        assertEquals(OnboardingContentState.Ready(pagesWithSignIn), viewModel.uiState.value.contentState)
    }

    @Test
    fun `a second report of the device facts does not rebuild the page list`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        viewModel.resolveFacts(requiresRuntimePermission = true, canDeliver = false)
        advanceUntilIdle()
        val first = viewModel.uiState.value.contentState

        viewModel.resolveFacts(requiresRuntimePermission = false, canDeliver = true)
        advanceUntilIdle()

        assertTrue(first === viewModel.uiState.value.contentState)
    }

    @Test
    fun `FinishClicked records completion once and emits Finished`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.FinishClicked)
        advanceUntilIdle()

        coVerify(exactly = 1) { completeOnboardingUseCase() }
        assertEquals(listOf(OnboardingUiEffect.Finished), effects)
        effectJob.cancel()
    }

    @Test
    fun `on a replay SkipClicked records completion once and emits Finished`() = runTest(testDispatcher) {
        val viewModel = createViewModel(firstLaunch = false)
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.SkipClicked)
        advanceUntilIdle()

        coVerify(exactly = 1) { completeOnboardingUseCase() }
        assertEquals(listOf(OnboardingUiEffect.Finished), effects)
        effectJob.cancel()
    }

    @Test
    fun `on a replay SkipClicked followed by FinishClicked still emits a single Finished`() = runTest(testDispatcher) {
        val viewModel = createViewModel(firstLaunch = false)
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.SkipClicked)
        viewModel.onEvent(OnboardingUiEvent.FinishClicked)
        advanceUntilIdle()

        coVerify(exactly = 1) { completeOnboardingUseCase() }
        assertEquals(listOf(OnboardingUiEffect.Finished), effects)
        effectJob.cancel()
    }

    @Test
    fun `tapping FinishClicked twice emits Finished only once`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.FinishClicked)
        viewModel.onEvent(OnboardingUiEvent.FinishClicked)
        advanceUntilIdle()

        coVerify(exactly = 1) { completeOnboardingUseCase() }
        assertEquals(listOf(OnboardingUiEffect.Finished), effects)
        effectJob.cancel()
    }

    @Test
    fun `refreshes the platform catalogue on open`() = runTest(testDispatcher) {
        createViewModel()
        advanceUntilIdle()

        coVerify(exactly = 1) { syncPlatformCatalogUseCase() }
    }

    @Test
    fun `retrying shows Loading until the sync has finished, then Empty again`() = runTest(testDispatcher) {
        every { getKnownPlatformsUseCase() } returns flowOf(emptyList())
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(PlatformPickerContentState.Empty, viewModel.uiState.value.platformPicker)

        val gate = CompletableDeferred<AppResult<Unit>>()
        coEvery { syncPlatformCatalogUseCase() } coAnswers { gate.await() }
        viewModel.onEvent(OnboardingUiEvent.RetryPlatformSync)
        advanceUntilIdle()
        assertEquals(PlatformPickerContentState.Loading, viewModel.uiState.value.platformPicker)

        gate.complete(AppResult.success(Unit))
        advanceUntilIdle()
        assertEquals(PlatformPickerContentState.Empty, viewModel.uiState.value.platformPicker)
    }

    @Test
    fun `a retry that fails at once still shows Loading for the minimum feedback time`() =
        runTest(testDispatcher) {
            every { getKnownPlatformsUseCase() } returns flowOf(emptyList())
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onEvent(OnboardingUiEvent.RetryPlatformSync)
            runCurrent()

            assertEquals(PlatformPickerContentState.Loading, viewModel.uiState.value.platformPicker)
            advanceUntilIdle()
            assertEquals(PlatformPickerContentState.Empty, viewModel.uiState.value.platformPicker)
        }

    @Test
    fun `RetryPlatformSync syncs the catalogue again`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.RetryPlatformSync)
        advanceUntilIdle()

        coVerify(exactly = 2) { syncPlatformCatalogUseCase() }
    }

    @Test
    fun `PlatformToggled calls the toggle use case with that platform and checks the row`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onEvent(OnboardingUiEvent.PlatformToggled(switch.id))
            advanceUntilIdle()

            coVerify(exactly = 1) { toggleOwnedPlatformUseCase(switch.id) }
            val selected = (viewModel.uiState.value.platformPicker as PlatformPickerContentState.Success)
                .platforms.filter { it.isSelected }.map { it.id }
            assertEquals(listOf(switch.id), selected)
        }

    @Test
    fun `the selected platform count follows the stored selection`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(0, viewModel.uiState.value.selectedPlatformCount)

        storedSelection.value = setOf(ps5.id, pc.id)
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.selectedPlatformCount)
    }

    @Test
    fun `the picker stays Loading until the entry-time selection has been read`() = runTest(testDispatcher) {
        every { getSelectedPlatformIdsUseCase() } returns MutableSharedFlow()

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(PlatformPickerContentState.Loading, viewModel.uiState.value.platformPicker)
    }

    @Test
    fun `a replay lists the platforms already owned first`() = runTest(testDispatcher) {
        storedSelection.value = setOf(ps5.id)

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(
            listOf("PlayStation 5", "Nintendo Switch", "PC (Microsoft Windows)"),
            viewModel.platformNames()
        )
    }

    @Test
    fun `typing in the search field narrows the list and ClearPlatformQuery restores it`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.textFieldState.setTextAndPlaceCursorAtEnd("nintendo")
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()
            assertEquals(listOf("Nintendo Switch"), viewModel.platformNames())

            viewModel.onEvent(OnboardingUiEvent.ClearPlatformQuery)
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()
            assertEquals(3, viewModel.platformNames().size)
        }

    @Test
    fun `the reminders page is last when the device needs a permission that is not granted`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()

            viewModel.resolveFacts(requiresRuntimePermission = true, canDeliver = false)
            advanceUntilIdle()

            assertEquals(
                OnboardingContentState.Ready(pagesWithSignIn + OnboardingPage.Reminders),
                viewModel.uiState.value.contentState
            )
        }

    @Test
    fun `the reminders page is absent when the device needs no runtime permission`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()

            viewModel.resolveFacts(requiresRuntimePermission = false, canDeliver = false)
            advanceUntilIdle()

            assertEquals(
                OnboardingContentState.Ready(pagesWithSignIn),
                viewModel.uiState.value.contentState
            )
        }

    @Test
    fun `the reminders page is absent when notifications can already be delivered`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()

            viewModel.resolveFacts(requiresRuntimePermission = true, canDeliver = true)
            advanceUntilIdle()

            assertEquals(
                OnboardingContentState.Ready(pagesWithSignIn),
                viewModel.uiState.value.contentState
            )
        }

    @Test
    fun `the reminders step starts Undecided`() = runTest(testDispatcher) {
        assertEquals(ReminderStepState.Undecided, createViewModel().uiState.value.reminderStep)
    }

    @Test
    fun `AllowNotificationsClicked asks the screen to show the system request`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.AllowNotificationsClicked)
        advanceUntilIdle()

        assertEquals(listOf(OnboardingUiEffect.RequestNotificationPermission), effects)
        assertEquals(ReminderStepState.Undecided, viewModel.uiState.value.reminderStep)
        effectJob.cancel()
    }

    @Test
    fun `a granted system result moves the step to Granted`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.NotificationPermissionResult(granted = true))
        advanceUntilIdle()

        assertEquals(ReminderStepState.Granted, viewModel.uiState.value.reminderStep)
    }

    @Test
    fun `a denied system result moves the step to Declined`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.NotificationPermissionResult(granted = false))
        advanceUntilIdle()

        assertEquals(ReminderStepState.Declined, viewModel.uiState.value.reminderStep)
    }

    @Test
    fun `NotNowClicked declines without ever showing the system request`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.NotNowClicked)
        advanceUntilIdle()

        assertEquals(ReminderStepState.Declined, viewModel.uiState.value.reminderStep)
        assertTrue(effects.isEmpty())
        effectJob.cancel()
    }

    @Test
    fun `granting from system settings after declining moves the step to Granted`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            viewModel.onEvent(OnboardingUiEvent.NotNowClicked)

            viewModel.onEvent(OnboardingUiEvent.PermissionStateChanged(canDeliver = false))
            assertEquals(ReminderStepState.Declined, viewModel.uiState.value.reminderStep)

            viewModel.onEvent(OnboardingUiEvent.PermissionStateChanged(canDeliver = true))
            assertEquals(ReminderStepState.Granted, viewModel.uiState.value.reminderStep)
        }

    @Test
    fun `a permission state change does not touch an undecided step`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.PermissionStateChanged(canDeliver = true))

        assertEquals(ReminderStepState.Undecided, viewModel.uiState.value.reminderStep)
    }

    @Test
    fun `finishing from a declined step still completes the flow`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
        viewModel.onEvent(OnboardingUiEvent.NotNowClicked)
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.FinishClicked)
        advanceUntilIdle()

        coVerify(exactly = 1) { completeOnboardingUseCase() }
        assertEquals(listOf(OnboardingUiEffect.Finished), effects)
        effectJob.cancel()
    }

    // ---- sign-in step ----

    private fun OnboardingViewModel.signInStep() = uiState.value.signInStep

    @Test
    fun `a first launch with no account puts the sign-in page second`() = runTest(testDispatcher) {
        val viewModel = createViewModel(firstLaunch = true)

        viewModel.resolveFacts(requiresRuntimePermission = false)
        advanceUntilIdle()

        assertEquals(OnboardingContentState.Ready(pagesWithSignIn), viewModel.uiState.value.contentState)
    }

    @Test
    fun `the page list waits for the account read as well as the device facts`() = runTest(testDispatcher) {
        val account = MutableSharedFlow<Account?>()
        every { observeAccountUseCase() } returns account
        val viewModel = createViewModel()

        viewModel.resolveFacts(requiresRuntimePermission = false)
        advanceUntilIdle()
        assertEquals(OnboardingContentState.Loading, viewModel.uiState.value.contentState)

        account.emit(null)
        advanceUntilIdle()
        assertEquals(OnboardingContentState.Ready(pagesWithSignIn), viewModel.uiState.value.contentState)
    }

    @Test
    fun `an already signed-in user gets no sign-in page and nothing is restored`() = runTest(testDispatcher) {
        every { observeAccountUseCase() } returns flowOf(account)
        val viewModel = createViewModel()

        viewModel.resolveFacts(requiresRuntimePermission = false)
        advanceUntilIdle()

        assertEquals(OnboardingContentState.Ready(pagesWithoutReminders), viewModel.uiState.value.contentState)
        coVerify(exactly = 0) { getBackupInfoUseCase() }
        coVerify(exactly = 0) { restoreBackupUseCase() }
    }

    @Test
    fun `the sign-in provider comes from the use case`() = runTest(testDispatcher) {
        every { getSignInProviderUseCase() } returns AuthProvider.APPLE

        assertEquals(AuthProvider.APPLE, createViewModel().uiState.value.signInProvider)
    }

    @Test
    fun `signing in with a backup restores it once, with no confirmation, and pins the restored platforms`() =
        runTest(testDispatcher) {
            coEvery { getBackupInfoUseCase() } returns AppResult.success(backupInfo)
            coEvery { restoreBackupUseCase() } coAnswers {
                storedSelection.value = setOf(ps5.id)
                AppResult.success(backupInfo)
            }
            val viewModel = createViewModel()
            viewModel.resolveFacts(requiresRuntimePermission = false)
            advanceUntilIdle()

            viewModel.onEvent(OnboardingUiEvent.SignInClicked)
            advanceUntilIdle()

            assertEquals(SignInStepState.SignedIn(restored = true), viewModel.signInStep())
            coVerify(exactly = 1) { restoreBackupUseCase() }
            // The restored pick floats to the top of the platforms step.
            assertEquals(ps5.name, viewModel.platformNames().first())
        }

    @Test
    fun `a second tap while restoring is ignored`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { getBackupInfoUseCase() } returns AppResult.success(backupInfo)
        coEvery { restoreBackupUseCase() } coAnswers {
            gate.await()
            AppResult.success(backupInfo)
        }
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        runCurrent()
        assertEquals(SignInStepState.Restoring, viewModel.signInStep())
        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        gate.complete(Unit)
        advanceUntilIdle()

        coVerify(exactly = 1) { signInUseCase(any()) }
        coVerify(exactly = 1) { restoreBackupUseCase() }
        assertEquals(SignInStepState.SignedIn(restored = true), viewModel.signInStep())
    }

    @Test
    fun `a cancelled sign-in ends in SignInFailed with the optional-sign-in text`() = runTest(testDispatcher) {
        coEvery { signInUseCase(any()) } returns AppResult.failure(RepositoryError.SignInCancelled)
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()

        assertEquals(
            SignInStepState.SignInFailed(UiText.StringResource(Res.string.onboarding_sign_in_cancelled)),
            viewModel.signInStep()
        )
    }

    @Test
    fun `a failed sign-in can be retried and goes through SigningIn again`() = runTest(testDispatcher) {
        coEvery { signInUseCase(any()) } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = createViewModel()
        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()
        assertTrue(viewModel.signInStep() is SignInStepState.SignInFailed)

        coEvery { signInUseCase(any()) } returns AppResult.success(account)
        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        runCurrent()
        advanceUntilIdle()

        assertEquals(SignInStepState.SignedIn(restored = false), viewModel.signInStep())
        coVerify(exactly = 2) { signInUseCase(any()) }
    }

    @Test
    fun `signing in or restoring never records the flow as completed`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.success(backupInfo)
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()

        assertEquals(SignInStepState.SignedIn(restored = true), viewModel.signInStep())
        coVerify(exactly = 0) { completeOnboardingUseCase() }
    }

    // ---- never trapped, never skipped ----

    @Test
    fun `a first launch cannot be skipped`() = runTest(testDispatcher) {
        val viewModel = createViewModel(firstLaunch = true)
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
        advanceUntilIdle()

        viewModel.onEvent(OnboardingUiEvent.SkipClicked)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.canSkip)
        coVerify(exactly = 0) { completeOnboardingUseCase() }
        assertTrue(effects.isEmpty())
        effectJob.cancel()
    }

    @Test
    fun `an offline sign-in ends in SignInFailed with the no-network text`() = runTest(testDispatcher) {
        coEvery { signInUseCase(any()) } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()

        assertEquals(SignInStepState.SignInFailed(RepositoryError.NoNetwork.toUiText()), viewModel.signInStep())
    }

    @Test
    fun `a second tap while signing in calls the sign-in once`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { signInUseCase(any()) } coAnswers {
            gate.await()
            AppResult.success(account)
        }
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        runCurrent()
        assertEquals(SignInStepState.SigningIn, viewModel.signInStep())
        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        gate.complete(Unit)
        advanceUntilIdle()

        coVerify(exactly = 1) { signInUseCase(any()) }
    }

    @Test
    fun `a backup read failure ends in RestoreFailed without restoring`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()

        assertEquals(SignInStepState.RestoreFailed(RepositoryError.NoNetwork.toUiText()), viewModel.signInStep())
        coVerify(exactly = 0) { restoreBackupUseCase() }
    }

    @Test
    fun `retrying a failed restore restores again without signing in again`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.success(backupInfo)
        coEvery { restoreBackupUseCase() } returns AppResult.failure(RepositoryError.BackupUnreadable)
        val viewModel = createViewModel()
        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()
        assertEquals(SignInStepState.RestoreFailed(RepositoryError.BackupUnreadable.toUiText()), viewModel.signInStep())

        coEvery { restoreBackupUseCase() } returns AppResult.success(backupInfo)
        viewModel.onEvent(OnboardingUiEvent.RestoreRetryClicked)
        assertEquals(SignInStepState.Restoring, viewModel.signInStep())
        advanceUntilIdle()

        assertEquals(SignInStepState.SignedIn(restored = true), viewModel.signInStep())
        coVerify(exactly = 1) { signInUseCase(any()) }
        coVerify(exactly = 2) { restoreBackupUseCase() }
    }

    @Test
    fun `a failed restore ignores a sign-in tap and a restore retry ignores any other step`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.RestoreRetryClicked)
        advanceUntilIdle()
        assertEquals(SignInStepState.Idle, viewModel.signInStep())

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()
        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()

        assertTrue(viewModel.signInStep() is SignInStepState.RestoreFailed)
        coVerify(exactly = 1) { signInUseCase(any()) }
    }

    // ---- no backup (US2) ----

    @Test
    fun `signing in to an account with no backup restores nothing`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()

        assertEquals(SignInStepState.SignedIn(restored = false), viewModel.signInStep())
        coVerify(exactly = 1) { getBackupInfoUseCase() }
        coVerify(exactly = 0) { restoreBackupUseCase() }
        coVerify(exactly = 0) { completeOnboardingUseCase() }
    }

    @Test
    fun `after signing in, finishing the tour records completion once and sends Finished once`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            val effects = mutableListOf<OnboardingUiEffect>()
            val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }
            viewModel.resolveFacts(requiresRuntimePermission = false)
            viewModel.onEvent(OnboardingUiEvent.SignInClicked)
            advanceUntilIdle()
            coVerify(exactly = 0) { completeOnboardingUseCase() }

            viewModel.onEvent(OnboardingUiEvent.FinishClicked)
            viewModel.onEvent(OnboardingUiEvent.FinishClicked)
            advanceUntilIdle()

            coVerify(exactly = 1) { completeOnboardingUseCase() }
            assertEquals(listOf(OnboardingUiEffect.Finished), effects)
            effectJob.cancel()
        }

    // ---- replay from Settings (US4) ----

    @Test
    fun `a replay has no sign-in page even with no account, and can be skipped`() = runTest(testDispatcher) {
        val viewModel = createViewModel(firstLaunch = false)

        viewModel.resolveFacts(requiresRuntimePermission = false)
        advanceUntilIdle()

        assertEquals(OnboardingContentState.Ready(pagesWithoutReminders), viewModel.uiState.value.contentState)
        assertTrue(viewModel.uiState.value.canSkip)
    }

    @Test
    fun `a replay reads the account once and touches nothing else of the cloud`() = runTest(testDispatcher) {
        val viewModel = createViewModel(firstLaunch = false)
        val effects = mutableListOf<OnboardingUiEffect>()
        val effectJob = launch { viewModel.uiEffect.collect { effects.add(it) } }

        viewModel.resolveFacts(requiresRuntimePermission = false)
        viewModel.onEvent(OnboardingUiEvent.SkipClicked)
        advanceUntilIdle()

        coVerify(exactly = 1) { completeOnboardingUseCase() }
        assertEquals(listOf(OnboardingUiEffect.Finished), effects)
        verify(exactly = 1) { observeAccountUseCase() }
        coVerify(exactly = 0) { signInUseCase(any()) }
        coVerify(exactly = 0) { getBackupInfoUseCase() }
        coVerify(exactly = 0) { restoreBackupUseCase() }
        effectJob.cancel()
    }

    // ---- continuing past the sign-in page ----

    @Test
    fun `continuing without an account opens the rest of the tour and records nothing`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        viewModel.resolveFacts(requiresRuntimePermission = false)
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.reachablePageCount)

        viewModel.onEvent(OnboardingUiEvent.ContinuePastSignInClicked)
        advanceUntilIdle()

        assertEquals(pagesWithSignIn.size, viewModel.uiState.value.reachablePageCount)
        assertEquals(SignInStepState.Idle, viewModel.signInStep())
        coVerify(exactly = 0) { completeOnboardingUseCase() }
        coVerify(exactly = 0) { signInUseCase(any()) }
    }

    @Test
    fun `continuing is ignored while a sign-in runs`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { signInUseCase(any()) } coAnswers {
            gate.await()
            AppResult.failure(RepositoryError.SignInCancelled)
        }
        val viewModel = createViewModel()

        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        runCurrent()
        viewModel.onEvent(OnboardingUiEvent.ContinuePastSignInClicked)
        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.continuedPastSignIn)
    }

    @Test
    fun `continuing after a failed restore opens the rest of the tour`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = createViewModel()
        viewModel.resolveFacts(requiresRuntimePermission = false)
        viewModel.onEvent(OnboardingUiEvent.SignInClicked)
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.reachablePageCount)

        viewModel.onEvent(OnboardingUiEvent.ContinuePastSignInClicked)
        advanceUntilIdle()

        assertEquals(pagesWithSignIn.size, viewModel.uiState.value.reachablePageCount)
    }
}
