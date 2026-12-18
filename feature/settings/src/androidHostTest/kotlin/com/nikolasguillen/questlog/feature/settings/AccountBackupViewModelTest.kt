package com.nikolasguillen.questlog.feature.settings

import com.nikolasguillen.questlog.core.domain.usecase.account.DeleteAccountUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.GetSignInProviderUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.ObserveAccountUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.SignInUseCase
import com.nikolasguillen.questlog.core.domain.usecase.account.SignOutUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.BackUpUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.DecideSignInBackupUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.GetBackupInfoUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.HasLocalUserDataUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.ObserveAutoBackupStateUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.RestoreBackupUseCase
import com.nikolasguillen.questlog.core.domain.usecase.backup.SetAutoBackupEnabledUseCase
import com.nikolasguillen.questlog.core.model.Account
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.AuthProvider
import com.nikolasguillen.questlog.core.model.AutoBackupPauseReason
import com.nikolasguillen.questlog.core.model.AutoBackupState
import com.nikolasguillen.questlog.core.model.AutoBackupStatus
import com.nikolasguillen.questlog.core.model.BackupInfo
import com.nikolasguillen.questlog.core.model.LocalDataSummary
import com.nikolasguillen.questlog.core.model.RepositoryError
import com.nikolasguillen.questlog.core.model.SignInBackupDecision
import com.nikolasguillen.questlog.core.ui.mapper.toUiText
import com.nikolasguillen.questlog.feature.settings.model.AccountBackupDialog
import com.nikolasguillen.questlog.feature.settings.model.AccountBackupUiEffect
import com.nikolasguillen.questlog.feature.settings.model.AccountBackupUiEvent
import com.nikolasguillen.questlog.feature.settings.model.AutoBackupUiModel
import com.nikolasguillen.questlog.feature.settings.model.BackupSide
import com.nikolasguillen.questlog.feature.settings.model.BackupStatusUiModel
import com.nikolasguillen.questlog.feature.settings.mapper.toBackUpFailedUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toBackupChoiceUiModel
import com.nikolasguillen.questlog.feature.settings.mapper.toCheckFailedUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toOverwrittenUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toRestoreFailedUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toRestoredUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toUiModel
import com.nikolasguillen.questlog.feature.settings.model.CloudOperation
import com.nikolasguillen.questlog.feature.settings.resources.Res
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_account_deleted
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_offline
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_paused_empty
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_paused_other_backup
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_problem
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_saving
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_sign_in_again
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_up_to_date
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_signed_in_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_signed_out_message
import com.nikolasguillen.questlog.core.ui.model.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.runs
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant

/**
 * Covers the Account & backup screen's state machine: signed out and signed in, the backup status that follows a
 * sign-in, a closed sign-in sheet saying nothing while any other failure says its cause, the empty-device
 * confirmation before a backup, and the one-operation-at-a-time rule, including that the busy flag is cleared after a
 * success, a failure and a cancellation. Also what a sign-in made on this screen does next with the account's backup:
 * the decision is mocked, and nothing but that sign-in asks for it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountBackupViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val account = MutableStateFlow<Account?>(null)
    private val observeAccountUseCase = mockk<ObserveAccountUseCase>()
    private val signInUseCase = mockk<SignInUseCase>()
    private val getSignInProviderUseCase = mockk<GetSignInProviderUseCase>()
    private val getBackupInfoUseCase = mockk<GetBackupInfoUseCase>()
    private val backUpUseCase = mockk<BackUpUseCase>()
    private val restoreBackupUseCase = mockk<RestoreBackupUseCase>()
    private val hasLocalUserDataUseCase = mockk<HasLocalUserDataUseCase>()
    private val signOutUseCase = mockk<SignOutUseCase>()
    private val deleteAccountUseCase = mockk<DeleteAccountUseCase>()
    private val observeAutoBackupStateUseCase = mockk<ObserveAutoBackupStateUseCase>()
    private val setAutoBackupEnabledUseCase = mockk<SetAutoBackupEnabledUseCase>()
    private val decideSignInBackupUseCase = mockk<DecideSignInBackupUseCase>()

    // Unavailable by default, so the tests written before automatic backup are unaffected.
    private val autoBackup = MutableStateFlow(
        AutoBackupState(
            available = false, enabled = false, consentAccepted = false, status = AutoBackupStatus.Inactive,
            lastBackup = null
        )
    )

    private val signedIn = Account(id = "uid-1", email = "ada@example.com", providers = setOf(AuthProvider.GOOGLE))
    private val info = BackupInfo(createdAt = Instant.fromEpochMilliseconds(1_750_000_000_000L), listCount = 2, gameCount = 5)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { observeAccountUseCase() } returns account
        every { getSignInProviderUseCase() } returns AuthProvider.GOOGLE
        coEvery { getBackupInfoUseCase() } returns AppResult.success(null)
        coEvery { hasLocalUserDataUseCase() } returns true
        every { observeAutoBackupStateUseCase() } returns autoBackup
        coEvery { setAutoBackupEnabledUseCase(any()) } just runs
        // Nothing to do after a sign-in, so the tests written before the follow-up keep their meaning.
        coEvery { decideSignInBackupUseCase() } returns AppResult.success(SignInBackupDecision.NothingToDo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = AccountBackupViewModel(
        observeAccountUseCase, signInUseCase, getSignInProviderUseCase, getBackupInfoUseCase, backUpUseCase, restoreBackupUseCase,
        hasLocalUserDataUseCase, signOutUseCase, deleteAccountUseCase, observeAutoBackupStateUseCase,
        setAutoBackupEnabledUseCase, decideSignInBackupUseCase
    )

    private fun kotlinx.coroutines.test.TestScope.collectEffects(viewModel: AccountBackupViewModel): List<AccountBackupUiEffect> {
        val effects = mutableListOf<AccountBackupUiEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiEffect.collect { effects += it } }
        return effects
    }

    @Test
    fun `the screen names the sign-in method the platform offers`() = runTest(testDispatcher) {
        every { getSignInProviderUseCase() } returns AuthProvider.APPLE

        assertEquals(AuthProvider.APPLE, viewModel().uiState.value.signInProvider)
    }

    @Test
    fun `nobody signed in leaves the screen signed out`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.account)
        assertEquals(BackupStatusUiModel.Loading, viewModel.uiState.value.backup)
        coVerify(exactly = 0) { getBackupInfoUseCase() }
    }

    @Test
    fun `signing in succeeds and shows the account`() = runTest(testDispatcher) {
        coEvery { signInUseCase(any()) } coAnswers {
            account.value = signedIn
            AppResult.success(signedIn)
        }
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("ada@example.com", state.account?.email)
        assertEquals(listOf(AuthProvider.GOOGLE), state.account?.linkedProviders)
        assertNull(state.runningOperation)
        assertTrue(effects.isEmpty())
        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.SIGN_IN,
                UiText.StringResource(Res.string.account_backup_signed_in_message)
            ),
            state.dialog
        )
    }

    @Test
    fun `once the account is picked a dialog shows that cannot be dismissed until sign-in ends`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { signInUseCase(any()) } coAnswers {
            firstArg<() -> Unit>().invoke()
            gate.await()
            account.value = signedIn
            AppResult.success(signedIn)
        }
        val viewModel = viewModel()

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()
        assertEquals(AccountBackupDialog.AccountChange(CloudOperation.SIGN_IN), viewModel.uiState.value.dialog)

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        assertEquals(AccountBackupDialog.AccountChange(CloudOperation.SIGN_IN), viewModel.uiState.value.dialog)

        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue((viewModel.uiState.value.dialog as AccountBackupDialog.AccountChange).outcome != null)

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        assertNull(viewModel.uiState.value.dialog)
    }

    @Test
    fun `no dialog shows while the user is still choosing an account`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { signInUseCase(any()) } coAnswers {
            gate.await()
            AppResult.failure(RepositoryError.SignInCancelled)
        }
        val viewModel = viewModel()

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        assertEquals(CloudOperation.SIGN_IN, viewModel.uiState.value.runningOperation)
        assertNull(viewModel.uiState.value.dialog)

        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.dialog)
    }

    @Test
    fun `a failed sign-in shows its cause`() = runTest(testDispatcher) {
        coEvery { signInUseCase(any()) } returns AppResult.failure(RepositoryError.AccountExistsWithOtherMethod)
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        assertTrue(effects.isEmpty())
        assertEquals(
            AccountBackupDialog.AccountChange(CloudOperation.SIGN_IN, RepositoryError.AccountExistsWithOtherMethod.toUiText()),
            viewModel.uiState.value.dialog
        )
        assertNull(viewModel.uiState.value.runningOperation)
    }

    @Test
    fun `a closed sign-in sheet closes the dialog and says nothing`() = runTest(testDispatcher) {
        coEvery { signInUseCase(any()) } returns AppResult.failure(RepositoryError.SignInCancelled)
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        assertTrue(effects.isEmpty())
        assertNull(viewModel.uiState.value.dialog)
        assertNull(viewModel.uiState.value.runningOperation)
    }

    @Test
    fun `signed in with no backup shows none`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        assertEquals(BackupStatusUiModel.None, viewModel.uiState.value.backup)
    }

    @Test
    fun `signed in with a backup shows it`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        val backup = viewModel.uiState.value.backup
        assertTrue(backup is BackupStatusUiModel.Available)
    }

    @Test
    fun `the backup shows as loading until it has been read, and again on retry`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { getBackupInfoUseCase() } coAnswers {
            gate.await()
            AppResult.failure(RepositoryError.NoNetwork)
        }
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()
        assertEquals(BackupStatusUiModel.Loading, viewModel.uiState.value.backup)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(BackupStatusUiModel.Unknown, viewModel.uiState.value.backup)

        val retryGate = CompletableDeferred<Unit>()
        coEvery { getBackupInfoUseCase() } coAnswers {
            retryGate.await()
            AppResult.success(null)
        }
        viewModel.onEvent(AccountBackupUiEvent.Retry)
        advanceUntilIdle()
        assertEquals(BackupStatusUiModel.Loading, viewModel.uiState.value.backup)

        retryGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(BackupStatusUiModel.None, viewModel.uiState.value.backup)
    }

    @Test
    fun `an unreachable backup shows unknown and retry reads it again`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()
        assertEquals(BackupStatusUiModel.Unknown, viewModel.uiState.value.backup)

        coEvery { getBackupInfoUseCase() } returns AppResult.success(null)
        viewModel.onEvent(AccountBackupUiEvent.Retry)
        advanceUntilIdle()

        assertEquals(BackupStatusUiModel.None, viewModel.uiState.value.backup)
    }

    @Test
    fun `back up with local data runs the backup directly`() = runTest(testDispatcher) {
        coEvery { backUpUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()

        coVerify(exactly = 1) { backUpUseCase() }
        assertNull(viewModel.uiState.value.dialog)
        assertTrue(viewModel.uiState.value.backup is BackupStatusUiModel.Available)
        assertEquals(1, effects.size)
        assertNull(viewModel.uiState.value.runningOperation)
    }

    @Test
    fun `back up with no local data asks first and runs nothing until confirmed`() = runTest(testDispatcher) {
        coEvery { hasLocalUserDataUseCase() } returns false
        coEvery { backUpUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()

        assertEquals(AccountBackupDialog.ConfirmEmptyBackup, viewModel.uiState.value.dialog)
        assertNull(viewModel.uiState.value.runningOperation)
        coVerify(exactly = 0) { backUpUseCase() }

        viewModel.onEvent(AccountBackupUiEvent.ConfirmEmptyBackup)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 1) { backUpUseCase() }
    }

    @Test
    fun `dismissing the dialog closes it and runs nothing`() = runTest(testDispatcher) {
        coEvery { hasLocalUserDataUseCase() } returns false
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { backUpUseCase() }
    }

    @Test
    fun `the busy flag is set while a backup runs and a second tap is ignored`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { backUpUseCase() } coAnswers {
            gate.await()
            AppResult.success(info)
        }
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()
        assertEquals(CloudOperation.BACK_UP, viewModel.uiState.value.runningOperation)

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()

        coVerify(exactly = 1) { backUpUseCase() }
        assertNull(viewModel.uiState.value.runningOperation)
    }

    @Test
    fun `the busy flag is cleared after a failed backup`() = runTest(testDispatcher) {
        coEvery { backUpUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.runningOperation)
        assertEquals(listOf<AccountBackupUiEffect>(AccountBackupUiEffect.ShowMessage(RepositoryError.NoNetwork.toUiText())), effects)
    }

    @Test
    fun `the busy flag is cleared after a cancelled backup`() = runTest(testDispatcher) {
        coEvery { backUpUseCase() } coAnswers { throw CancellationException("scope closed") }
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.runningOperation)
    }

    @Test
    fun `a backup that finds nobody signed in shows the message`() = runTest(testDispatcher) {
        coEvery { backUpUseCase() } returns AppResult.failure(RepositoryError.NotSignedIn)
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()

        assertEquals(1, effects.size)
        assertNotNull(effects.single())
        assertEquals(AccountBackupUiEffect.ShowMessage(RepositoryError.NotSignedIn.toUiText()), effects.single())
    }

    @Test
    fun `signing out elsewhere returns the screen to signed out`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        account.value = null
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.account)
        assertEquals(BackupStatusUiModel.Loading, viewModel.uiState.value.backup)
    }

    // ---- restore ----

    @Test
    fun `restore with local data asks first and runs nothing`() = runTest(testDispatcher) {
        coEvery { restoreBackupUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.Restore)
        advanceUntilIdle()

        assertEquals(AccountBackupDialog.ConfirmRestore, viewModel.uiState.value.dialog)
        assertNull(viewModel.uiState.value.runningOperation)
        coVerify(exactly = 0) { restoreBackupUseCase() }
    }

    @Test
    fun `dismissing the restore dialog leaves the use case uncalled`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.Restore)
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { restoreBackupUseCase() }
    }

    @Test
    fun `confirming the restore runs it, shows the result and refreshes the backup`() = runTest(testDispatcher) {
        coEvery { restoreBackupUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.Restore)
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.ConfirmRestore)
        advanceUntilIdle()

        coVerify(exactly = 1) { restoreBackupUseCase() }
        assertNull(viewModel.uiState.value.dialog)
        assertNull(viewModel.uiState.value.runningOperation)
        assertTrue(viewModel.uiState.value.backup is BackupStatusUiModel.Available)
        assertEquals(1, effects.size)
    }

    @Test
    fun `restore on an empty device runs without asking`() = runTest(testDispatcher) {
        coEvery { hasLocalUserDataUseCase() } returns false
        coEvery { restoreBackupUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.Restore)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 1) { restoreBackupUseCase() }
    }

    @Test
    fun `each restore failure shows its own text`() = runTest(testDispatcher) {
        coEvery { hasLocalUserDataUseCase() } returns false
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()

        listOf(
            RepositoryError.BackupNotFound,
            RepositoryError.BackupFromNewerVersion,
            RepositoryError.BackupUnreadable
        ).forEach { error ->
            coEvery { restoreBackupUseCase() } returns AppResult.failure(error)
            viewModel.onEvent(AccountBackupUiEvent.Restore)
            advanceUntilIdle()
        }

        assertEquals(
            listOf<AccountBackupUiEffect>(
                AccountBackupUiEffect.ShowMessage(RepositoryError.BackupNotFound.toUiText()),
                AccountBackupUiEffect.ShowMessage(RepositoryError.BackupFromNewerVersion.toUiText()),
                AccountBackupUiEffect.ShowMessage(RepositoryError.BackupUnreadable.toUiText())
            ),
            effects
        )
        assertNull(viewModel.uiState.value.runningOperation)
    }

    @Test
    fun `a running restore blocks a backup and the busy flag is cleared after a cancellation`() = runTest(testDispatcher) {
        coEvery { hasLocalUserDataUseCase() } returns false
        val gate = CompletableDeferred<Unit>()
        coEvery { restoreBackupUseCase() } coAnswers {
            gate.await()
            throw CancellationException("scope closed")
        }
        coEvery { backUpUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.Restore)
        advanceUntilIdle()
        assertEquals(CloudOperation.RESTORE, viewModel.uiState.value.runningOperation)
        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()
        coVerify(exactly = 0) { backUpUseCase() }

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.runningOperation)
    }

    @Test
    fun `signing out runs the use case and reports it in a dialog that outlives the account`() = runTest(testDispatcher) {
        coEvery { signOutUseCase() } coAnswers {
            account.value = null
            AppResult.success(Unit)
        }
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.SignOut)
        viewModel.onEvent(AccountBackupUiEvent.ConfirmSignOut)
        advanceUntilIdle()

        coVerify(exactly = 1) { signOutUseCase() }
        coVerify(exactly = 0) { deleteAccountUseCase(any()) }
        assertNull(viewModel.uiState.value.account)
        assertNull(viewModel.uiState.value.runningOperation)
        assertTrue(effects.isEmpty())
        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.SIGN_OUT,
                UiText.StringResource(Res.string.account_backup_signed_out_message)
            ),
            viewModel.uiState.value.dialog
        )
    }

    @Test
    fun `sign out asks first and signs nobody out until confirmed`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.SignOut)
        advanceUntilIdle()

        assertEquals(AccountBackupDialog.ConfirmSignOut, viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { signOutUseCase() }

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { signOutUseCase() }
    }

    @Test
    fun `a failed sign out shows its cause and keeps the account`() = runTest(testDispatcher) {
        coEvery { signOutUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.SignOut)
        viewModel.onEvent(AccountBackupUiEvent.ConfirmSignOut)
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.account)
        assertNull(viewModel.uiState.value.runningOperation)
        assertTrue(effects.isEmpty())
        assertEquals(
            AccountBackupDialog.AccountChange(CloudOperation.SIGN_OUT, RepositoryError.NoNetwork.toUiText()),
            viewModel.uiState.value.dialog
        )
    }

    @Test
    fun `delete account asks first and runs nothing`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.DeleteAccount)
        advanceUntilIdle()

        assertEquals(AccountBackupDialog.ConfirmDeleteAccount, viewModel.uiState.value.dialog)
        assertNull(viewModel.uiState.value.runningOperation)
        coVerify(exactly = 0) { deleteAccountUseCase(any()) }
    }

    @Test
    fun `dismissing the delete dialog leaves the use case uncalled`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.DeleteAccount)

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { deleteAccountUseCase(any()) }
    }

    @Test
    fun `confirming the delete runs it, ends signed out and says so`() = runTest(testDispatcher) {
        coEvery { deleteAccountUseCase(any()) } coAnswers {
            account.value = null
            AppResult.success(Unit)
        }
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.DeleteAccount)

        viewModel.onEvent(AccountBackupUiEvent.ConfirmDeleteAccount)
        advanceUntilIdle()

        coVerify(exactly = 1) { deleteAccountUseCase(any()) }
        assertNull(viewModel.uiState.value.account)
        assertNull(viewModel.uiState.value.runningOperation)
        assertTrue(effects.isEmpty())
        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.DELETE_ACCOUNT,
                UiText.StringResource(Res.string.account_backup_account_deleted)
            ),
            viewModel.uiState.value.dialog
        )
    }

    @Test
    fun `once the account is picked a dialog shows that cannot be dismissed until the delete ends`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { deleteAccountUseCase(any()) } coAnswers {
            firstArg<() -> Unit>().invoke()
            gate.await()
            AppResult.success(Unit)
        }
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.DeleteAccount)
        viewModel.onEvent(AccountBackupUiEvent.ConfirmDeleteAccount)
        advanceUntilIdle()
        val running = AccountBackupDialog.AccountChange(CloudOperation.DELETE_ACCOUNT)
        assertEquals(running, viewModel.uiState.value.dialog)

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        assertEquals(running, viewModel.uiState.value.dialog)

        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue((viewModel.uiState.value.dialog as AccountBackupDialog.AccountChange).outcome != null)
    }

    @Test
    fun `no dialog shows while the provider's sheet is open and a closed sheet says nothing`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { deleteAccountUseCase(any()) } coAnswers {
            gate.await()
            AppResult.failure(RepositoryError.SignInCancelled)
        }
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.DeleteAccount)
        viewModel.onEvent(AccountBackupUiEvent.ConfirmDeleteAccount)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.dialog)

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        assertNull(viewModel.uiState.value.runningOperation)
        assertTrue(effects.isEmpty())
    }

    @Test
    fun `a failed delete shows its cause, stays signed in and reads the backup again`() = runTest(testDispatcher) {
        coEvery { deleteAccountUseCase(any()) } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.DeleteAccount)

        viewModel.onEvent(AccountBackupUiEvent.ConfirmDeleteAccount)
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.account)
        assertNull(viewModel.uiState.value.runningOperation)
        assertTrue(effects.isEmpty())
        assertEquals(
            AccountBackupDialog.AccountChange(CloudOperation.DELETE_ACCOUNT, RepositoryError.NoNetwork.toUiText()),
            viewModel.uiState.value.dialog
        )
        // Once when the account appeared, once after the failure: the backup may be gone though the account is not.
        coVerify(exactly = 2) { getBackupInfoUseCase() }
    }

    @Test
    fun `a running delete blocks sign out and the busy flag is cleared after a cancellation`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { deleteAccountUseCase(any()) } coAnswers {
            gate.await()
            throw CancellationException("scope closed")
        }
        coEvery { signOutUseCase() } returns AppResult.success(Unit)
        val viewModel = viewModel()
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.DeleteAccount)
        viewModel.onEvent(AccountBackupUiEvent.ConfirmDeleteAccount)
        advanceUntilIdle()
        assertEquals(CloudOperation.DELETE_ACCOUNT, viewModel.uiState.value.runningOperation)

        viewModel.onEvent(AccountBackupUiEvent.SignOut)
        viewModel.onEvent(AccountBackupUiEvent.DeleteAccount)
        advanceUntilIdle()
        coVerify(exactly = 0) { signOutUseCase() }
        assertNull(viewModel.uiState.value.dialog)

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.runningOperation)
    }

    // ---- automatic backup ----

    private fun autoBackup(
        status: AutoBackupStatus = AutoBackupStatus.UpToDate,
        enabled: Boolean = true,
        consentAccepted: Boolean = enabled,
        lastBackup: BackupInfo? = null
    ) = AutoBackupState(
        available = true, enabled = enabled, consentAccepted = consentAccepted, status = status, lastBackup = lastBackup
    )

    private fun kotlinx.coroutines.test.TestScope.signedInViewModel(): AccountBackupViewModel {
        account.value = signedIn
        return viewModel().also { advanceUntilIdle() }
    }

    @Test
    fun `nothing about automatic backup is drawn while it is unavailable`() = runTest(testDispatcher) {
        val viewModel = signedInViewModel()

        assertNull(viewModel.uiState.value.autoBackup)
        assertEquals(false, viewModel.uiState.value.autoBackupAvailable)
    }

    @Test
    fun `signed out the section is not drawn, and the explainer follows availability`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup()
        val viewModel = viewModel()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.autoBackup)
        assertTrue(viewModel.uiState.value.autoBackupAvailable)

        autoBackup.value = autoBackup.value.copy(available = false)
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.autoBackupAvailable)
    }

    @Test
    fun `signed in and available the section shows the switch and the status`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup()

        val viewModel = signedInViewModel()

        assertEquals(
            AutoBackupUiModel(
                enabled = true,
                status = UiText.StringResource(Res.string.account_backup_auto_status_up_to_date),
                isProblem = false
            ),
            viewModel.uiState.value.autoBackup
        )
    }

    @Test
    fun `signing out removes the section`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup()
        val viewModel = signedInViewModel()

        account.value = null
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.autoBackup)
    }

    @Test
    fun `turning it on the first time asks first and changes nothing yet`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup(status = AutoBackupStatus.Inactive, enabled = false, consentAccepted = false)
        val viewModel = signedInViewModel()

        viewModel.onEvent(AccountBackupUiEvent.SetAutoBackupEnabled(true))
        advanceUntilIdle()

        assertEquals(AccountBackupDialog.ConfirmAutoBackup, viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { setAutoBackupEnabledUseCase(any()) }
    }

    @Test
    fun `confirming turns it on and closes the dialog`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup(status = AutoBackupStatus.Inactive, enabled = false, consentAccepted = false)
        val viewModel = signedInViewModel()
        viewModel.onEvent(AccountBackupUiEvent.SetAutoBackupEnabled(true))

        viewModel.onEvent(AccountBackupUiEvent.ConfirmAutoBackup)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 1) { setAutoBackupEnabledUseCase(true) }
    }

    @Test
    fun `dismissing the confirmation leaves it off`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup(status = AutoBackupStatus.Inactive, enabled = false, consentAccepted = false)
        val viewModel = signedInViewModel()
        viewModel.onEvent(AccountBackupUiEvent.SetAutoBackupEnabled(true))

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { setAutoBackupEnabledUseCase(any()) }
    }

    @Test
    fun `once consent is given turning it on asks nothing`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup(status = AutoBackupStatus.Inactive, enabled = false, consentAccepted = true)
        val viewModel = signedInViewModel()

        viewModel.onEvent(AccountBackupUiEvent.SetAutoBackupEnabled(true))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 1) { setAutoBackupEnabledUseCase(true) }
    }

    @Test
    fun `turning it off never asks`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup()
        val viewModel = signedInViewModel()

        viewModel.onEvent(AccountBackupUiEvent.SetAutoBackupEnabled(false))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 1) { setAutoBackupEnabledUseCase(false) }
    }

    @Test
    fun `every status has its line, and pauses and failures are problems`() = runTest(testDispatcher) {
        val viewModel = signedInViewModel()
        val cases = listOf(
            AutoBackupStatus.Inactive to (null to false),
            AutoBackupStatus.Checking to (null to false),
            AutoBackupStatus.UpToDate to
                (UiText.StringResource(Res.string.account_backup_auto_status_up_to_date) to false),
            AutoBackupStatus.Pending to (UiText.StringResource(Res.string.account_backup_auto_status_saving) to false),
            AutoBackupStatus.Saving to (UiText.StringResource(Res.string.account_backup_auto_status_saving) to false),
            AutoBackupStatus.WaitingForConnection to
                (UiText.StringResource(Res.string.account_backup_auto_status_offline) to false),
            AutoBackupStatus.Paused(AutoBackupPauseReason.ACCOUNT_HAS_OTHER_BACKUP) to
                (UiText.StringResource(Res.string.account_backup_auto_status_paused_other_backup) to true),
            AutoBackupStatus.Paused(AutoBackupPauseReason.NOTHING_TO_BACK_UP) to
                (UiText.StringResource(Res.string.account_backup_auto_status_paused_empty) to true),
            AutoBackupStatus.Failed(RepositoryError.NotSignedIn) to
                (UiText.StringResource(Res.string.account_backup_auto_status_sign_in_again) to true),
            AutoBackupStatus.Failed(RepositoryError.BackupTooLarge) to (
                UiText.StringResource(
                    Res.string.account_backup_auto_status_problem,
                    RepositoryError.BackupTooLarge.toUiText()
                ) to true
            )
        )
        cases.forEach { (status, expected) ->
            autoBackup.value = autoBackup(status = status)
            advanceUntilIdle()

            val model = viewModel.uiState.value.autoBackup
            assertEquals("text of $status", expected.first, model?.status)
            assertEquals("problem of $status", expected.second, model?.isProblem)
        }
    }

    @Test
    fun `a newer automatic backup replaces the time on the card, an older one does not`() = runTest(testDispatcher) {
        coEvery { getBackupInfoUseCase() } returns AppResult.success(info)
        autoBackup.value = autoBackup(lastBackup = info)
        val viewModel = signedInViewModel()
        val newer = info.copy(createdAt = Instant.fromEpochMilliseconds(1_760_000_000_000L), gameCount = 6)
        val older = info.copy(createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000L), gameCount = 1)

        autoBackup.value = autoBackup(lastBackup = newer)
        advanceUntilIdle()
        assertEquals(newer.toUiModel(), viewModel.uiState.value.backup)

        autoBackup.value = autoBackup(lastBackup = older)
        advanceUntilIdle()
        assertEquals(newer.toUiModel(), viewModel.uiState.value.backup)
    }

    @Test
    fun `the first automatic backup replaces no backup yet`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup()
        val viewModel = signedInViewModel()
        assertEquals(BackupStatusUiModel.None, viewModel.uiState.value.backup)

        autoBackup.value = autoBackup(lastBackup = info)
        advanceUntilIdle()

        assertEquals(info.toUiModel(), viewModel.uiState.value.backup)
    }

    @Test
    fun `the manual backup and restore work as before with automatic backup on`() = runTest(testDispatcher) {
        autoBackup.value = autoBackup()
        coEvery { backUpUseCase() } returns AppResult.success(info)
        coEvery { restoreBackupUseCase() } returns AppResult.success(info)
        coEvery { hasLocalUserDataUseCase() } returns false
        val viewModel = signedInViewModel()

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()
        assertEquals(AccountBackupDialog.ConfirmEmptyBackup, viewModel.uiState.value.dialog)
        viewModel.onEvent(AccountBackupUiEvent.ConfirmEmptyBackup)
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.Restore)
        advanceUntilIdle()

        coVerify(exactly = 1) { backUpUseCase() }
        coVerify(exactly = 1) { restoreBackupUseCase() }
        assertEquals(info.toUiModel(), viewModel.uiState.value.backup)
        assertNull(viewModel.uiState.value.runningOperation)
    }

    // ---- the backup after a sign-in ----

    /** The provider's sheet picks [signedIn]: the dialog opens, then the account arrives. */
    private fun givenSignInSucceeds() {
        coEvery { signInUseCase(any()) } coAnswers {
            firstArg<() -> Unit>().invoke()
            account.value = signedIn
            AppResult.success(signedIn)
        }
    }

    private fun givenDecision(decision: SignInBackupDecision) {
        coEvery { decideSignInBackupUseCase() } returns AppResult.success(decision)
    }

    /** Every dialog the screen shows, in order, so a test can tell one that only flashed by. */
    private fun kotlinx.coroutines.test.TestScope.collectDialogs(
        viewModel: AccountBackupViewModel
    ): List<AccountBackupDialog?> {
        val dialogs = mutableListOf<AccountBackupDialog?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { dialogs += it.dialog }
        }
        return dialogs
    }

    @Test
    fun `signing in on an empty device restores the backup without asking`() = runTest(testDispatcher) {
        givenSignInSucceeds()
        givenDecision(SignInBackupDecision.RestoreWithoutAsking(info))
        coEvery { restoreBackupUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()
        val dialogs = collectDialogs(viewModel)

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        coVerify(exactly = 1) { restoreBackupUseCase() }
        coVerify(exactly = 0) { hasLocalUserDataUseCase() }
        assertTrue(dialogs.none { it == AccountBackupDialog.ConfirmRestore })
        assertTrue(AccountBackupDialog.AccountChange(CloudOperation.RESTORE) in dialogs)
    }

    @Test
    fun `while the restore after a sign-in runs, the dialog shows it and no other action starts`() = runTest(testDispatcher) {
        givenSignInSucceeds()
        givenDecision(SignInBackupDecision.RestoreWithoutAsking(info))
        val gate = CompletableDeferred<Unit>()
        coEvery { restoreBackupUseCase() } coAnswers {
            gate.await()
            AppResult.success(info)
        }
        coEvery { backUpUseCase() } returns AppResult.success(info)
        val viewModel = viewModel()

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        assertEquals(AccountBackupDialog.AccountChange(CloudOperation.RESTORE), viewModel.uiState.value.dialog)
        assertNotNull(viewModel.uiState.value.runningOperation)

        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        viewModel.onEvent(AccountBackupUiEvent.SignOut)
        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        advanceUntilIdle()

        coVerify(exactly = 0) { backUpUseCase() }
        coVerify(exactly = 0) { signOutUseCase() }
        assertEquals(AccountBackupDialog.AccountChange(CloudOperation.RESTORE), viewModel.uiState.value.dialog)

        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.runningOperation)
    }

    @Test
    fun `a restore after a sign-in says what came back and shows it on the card`() = runTest(testDispatcher) {
        givenSignInSucceeds()
        givenDecision(SignInBackupDecision.RestoreWithoutAsking(info))
        // Slower than the card's own first read, which finds no backup: only the restore can put it on the card.
        coEvery { restoreBackupUseCase() } coAnswers {
            delay(1_000)
            AppResult.success(info)
        }
        val viewModel = viewModel()
        val effects = collectEffects(viewModel)

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(AccountBackupDialog.AccountChange(CloudOperation.RESTORE, info.toRestoredUiText()), state.dialog)
        assertEquals(info.toUiModel(), state.backup)
        assertNull(state.runningOperation)
        assertTrue(effects.isEmpty())
    }

    @Test
    fun `a failed restore after a sign-in says nothing changed and keeps the account`() = runTest(testDispatcher) {
        givenSignInSucceeds()
        givenDecision(SignInBackupDecision.RestoreWithoutAsking(info))
        coEvery { restoreBackupUseCase() } returns AppResult.failure(RepositoryError.BackupFromNewerVersion)
        val viewModel = viewModel()

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.RESTORE,
                RepositoryError.BackupFromNewerVersion.toRestoreFailedUiText(),
                canRetry = true
            ),
            state.dialog
        )
        assertEquals("ada@example.com", state.account?.email)
        assertNull(state.runningOperation)
    }

    @Test
    fun `a sign-in with nothing to do ends signed in and touches neither side`() = runTest(testDispatcher) {
        givenSignInSucceeds()
        givenDecision(SignInBackupDecision.NothingToDo)
        val viewModel = viewModel()

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.SIGN_IN,
                UiText.StringResource(Res.string.account_backup_signed_in_message)
            ),
            viewModel.uiState.value.dialog
        )
        coVerify(exactly = 1) { decideSignInBackupUseCase() }
        coVerify(exactly = 0) { restoreBackupUseCase() }
        coVerify(exactly = 0) { backUpUseCase() }
    }

    @Test
    fun `an account that arrives without a sign-in here is never followed up`() = runTest(testDispatcher) {
        // Already signed in when the screen opens.
        account.value = signedIn
        viewModel()
        advanceUntilIdle()

        // Signed in elsewhere, or a second method linked: the account is emitted again.
        account.value = signedIn.copy(providers = setOf(AuthProvider.GOOGLE, AuthProvider.APPLE))
        advanceUntilIdle()

        coVerify(exactly = 0) { decideSignInBackupUseCase() }
    }

    @Test
    fun `a failed or cancelled sign-in is never followed up`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        listOf(RepositoryError.AccountExistsWithOtherMethod, RepositoryError.SignInCancelled).forEach { error ->
            coEvery { signInUseCase(any()) } returns AppResult.failure(error)
            viewModel.onEvent(AccountBackupUiEvent.SignIn)
            advanceUntilIdle()
            viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        }

        coVerify(exactly = 2) { signInUseCase(any()) }
        coVerify(exactly = 0) { decideSignInBackupUseCase() }
    }

    @Test
    fun `deleting the account or signing out is never followed up`() = runTest(testDispatcher) {
        coEvery { deleteAccountUseCase(any()) } coAnswers {
            account.value = null
            AppResult.success(Unit)
        }
        coEvery { signOutUseCase() } coAnswers {
            account.value = null
            AppResult.success(Unit)
        }
        val viewModel = signedInViewModel()

        viewModel.onEvent(AccountBackupUiEvent.ConfirmDeleteAccount)
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        account.value = signedIn
        advanceUntilIdle()
        viewModel.onEvent(AccountBackupUiEvent.ConfirmSignOut)
        advanceUntilIdle()

        coVerify(exactly = 1) { deleteAccountUseCase(any()) }
        coVerify(exactly = 1) { signOutUseCase() }
        coVerify(exactly = 0) { decideSignInBackupUseCase() }
    }

    // ---- the choice when both sides hold data ----

    private val askUser = SignInBackupDecision.AskUser(
        local = LocalDataSummary(gameCount = 12, listCount = 3, ownedPlatformCount = 2, hasUserData = true),
        cloud = info
    )

    private val choiceDialog = AccountBackupDialog.ChooseBackupSide(askUser.toBackupChoiceUiModel())

    /** Signed in from this screen on a device with data, with the choice open. */
    private fun kotlinx.coroutines.test.TestScope.viewModelWithChoice(): AccountBackupViewModel {
        givenSignInSucceeds()
        givenDecision(askUser)
        return viewModel().also {
            it.onEvent(AccountBackupUiEvent.SignIn)
            advanceUntilIdle()
        }
    }

    @Test
    fun `a device with its own data is asked, with Align to cloud selected, and nothing is written`() = runTest(testDispatcher) {
        val viewModel = viewModelWithChoice()

        val state = viewModel.uiState.value
        assertEquals(choiceDialog, state.dialog)
        assertEquals(BackupSide.ALIGN_TO_CLOUD, (state.dialog as AccountBackupDialog.ChooseBackupSide).selected)
        assertNull(state.runningOperation)
        coVerify(exactly = 0) { restoreBackupUseCase() }
        coVerify(exactly = 0) { backUpUseCase() }
    }

    @Test
    fun `selecting an option only moves the selection`() = runTest(testDispatcher) {
        val viewModel = viewModelWithChoice()

        viewModel.onEvent(AccountBackupUiEvent.SelectBackupSide(BackupSide.OVERWRITE_CLOUD))
        advanceUntilIdle()

        assertEquals(choiceDialog.copy(selected = BackupSide.OVERWRITE_CLOUD), viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { restoreBackupUseCase() }
        coVerify(exactly = 0) { backUpUseCase() }
    }

    @Test
    fun `selecting an option with no choice open is ignored`() = runTest(testDispatcher) {
        val viewModel = signedInViewModel()

        viewModel.onEvent(AccountBackupUiEvent.SelectBackupSide(BackupSide.OVERWRITE_CLOUD))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
    }

    @Test
    fun `confirming Align to cloud restores with no other question and says what came back`() = runTest(testDispatcher) {
        coEvery { restoreBackupUseCase() } returns AppResult.success(info)
        val viewModel = viewModelWithChoice()
        val dialogs = collectDialogs(viewModel)

        viewModel.onEvent(AccountBackupUiEvent.ConfirmBackupSide)
        advanceUntilIdle()

        coVerify(exactly = 1) { restoreBackupUseCase() }
        coVerify(exactly = 0) { backUpUseCase() }
        coVerify(exactly = 0) { hasLocalUserDataUseCase() }
        assertTrue(dialogs.none { it == AccountBackupDialog.ConfirmRestore })
        assertTrue(AccountBackupDialog.AccountChange(CloudOperation.RESTORE) in dialogs)
        val state = viewModel.uiState.value
        assertEquals(AccountBackupDialog.AccountChange(CloudOperation.RESTORE, info.toRestoredUiText()), state.dialog)
        assertEquals(info.toUiModel(), state.backup)
        assertNull(state.runningOperation)
    }

    @Test
    fun `confirming Overwrite cloud backs up with no other question and says what the backup holds`() = runTest(testDispatcher) {
        val overwritten = info.copy(createdAt = Instant.fromEpochMilliseconds(1_760_000_000_000L), gameCount = 12)
        coEvery { backUpUseCase() } returns AppResult.success(overwritten)
        val viewModel = viewModelWithChoice()
        val dialogs = collectDialogs(viewModel)

        viewModel.onEvent(AccountBackupUiEvent.SelectBackupSide(BackupSide.OVERWRITE_CLOUD))
        viewModel.onEvent(AccountBackupUiEvent.ConfirmBackupSide)
        advanceUntilIdle()

        coVerify(exactly = 1) { backUpUseCase() }
        coVerify(exactly = 0) { restoreBackupUseCase() }
        coVerify(exactly = 0) { hasLocalUserDataUseCase() }
        assertTrue(dialogs.none { it == AccountBackupDialog.ConfirmEmptyBackup })
        assertTrue(AccountBackupDialog.AccountChange(CloudOperation.BACK_UP) in dialogs)
        val state = viewModel.uiState.value
        assertEquals(
            AccountBackupDialog.AccountChange(CloudOperation.BACK_UP, overwritten.toOverwrittenUiText()),
            state.dialog
        )
        assertEquals(overwritten.toUiModel(), state.backup)
        assertNull(state.runningOperation)
    }

    @Test
    fun `each copy's failure says which side was left alone and keeps the account`() = runTest(testDispatcher) {
        coEvery { restoreBackupUseCase() } returns AppResult.failure(RepositoryError.BackupUnreadable)
        coEvery { backUpUseCase() } returns AppResult.failure(RepositoryError.BackupTooLarge)

        val aligning = viewModelWithChoice()
        aligning.onEvent(AccountBackupUiEvent.ConfirmBackupSide)
        advanceUntilIdle()
        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.RESTORE,
                RepositoryError.BackupUnreadable.toRestoreFailedUiText(),
                canRetry = true
            ),
            aligning.uiState.value.dialog
        )
        assertEquals("ada@example.com", aligning.uiState.value.account?.email)

        val overwriting = viewModelWithChoice()
        overwriting.onEvent(AccountBackupUiEvent.SelectBackupSide(BackupSide.OVERWRITE_CLOUD))
        overwriting.onEvent(AccountBackupUiEvent.ConfirmBackupSide)
        advanceUntilIdle()
        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.BACK_UP,
                RepositoryError.BackupTooLarge.toBackUpFailedUiText(),
                canRetry = true
            ),
            overwriting.uiState.value.dialog
        )
        assertEquals("ada@example.com", overwriting.uiState.value.account?.email)
        assertNull(overwriting.uiState.value.runningOperation)
    }

    @Test
    fun `deciding later closes the choice and writes nothing, and it is not asked again`() = runTest(testDispatcher) {
        val viewModel = viewModelWithChoice()

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.dialog)

        // The same account again, with a second method linked.
        account.value = signedIn.copy(providers = setOf(AuthProvider.GOOGLE, AuthProvider.APPLE))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 1) { decideSignInBackupUseCase() }
        coVerify(exactly = 0) { restoreBackupUseCase() }
        coVerify(exactly = 0) { backUpUseCase() }
    }

    @Test
    fun `confirming the choice while another operation runs is ignored`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { backUpUseCase() } coAnswers {
            gate.await()
            AppResult.success(info)
        }
        val viewModel = viewModelWithChoice()
        viewModel.onEvent(AccountBackupUiEvent.BackUp)
        advanceUntilIdle()
        assertEquals(CloudOperation.BACK_UP, viewModel.uiState.value.runningOperation)

        viewModel.onEvent(AccountBackupUiEvent.ConfirmBackupSide)
        advanceUntilIdle()

        coVerify(exactly = 0) { restoreBackupUseCase() }
        assertEquals(choiceDialog, viewModel.uiState.value.dialog)
        gate.complete(Unit)
        advanceUntilIdle()
    }

    // ---- failures after a sign-in, and retrying them ----

    private val AccountBackupViewModel.accountChange
        get() = uiState.value.dialog as AccountBackupDialog.AccountChange

    @Test
    fun `a backup that cannot be checked keeps the sign-in, says so and offers a retry`() = runTest(testDispatcher) {
        givenSignInSucceeds()
        coEvery { decideSignInBackupUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = viewModel()

        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.SIGN_IN,
                RepositoryError.NoNetwork.toCheckFailedUiText(),
                canRetry = true
            ),
            viewModel.uiState.value.dialog
        )
        assertEquals("ada@example.com", viewModel.uiState.value.account?.email)
        coVerify(exactly = 0) { restoreBackupUseCase() }
        coVerify(exactly = 0) { backUpUseCase() }
    }

    @Test
    fun `an expired session at any step offers no retry, and a retry event is ignored`() = runTest(testDispatcher) {
        coEvery { restoreBackupUseCase() } returns AppResult.failure(RepositoryError.NotSignedIn)
        coEvery { backUpUseCase() } returns AppResult.failure(RepositoryError.NotSignedIn)

        // The check.
        givenSignInSucceeds()
        coEvery { decideSignInBackupUseCase() } returns AppResult.failure(RepositoryError.NotSignedIn)
        val checking = viewModel()
        checking.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()
        assertEquals(false, checking.accountChange.canRetry)
        checking.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        advanceUntilIdle()
        coVerify(exactly = 1) { decideSignInBackupUseCase() }

        // The restore that follows it.
        givenDecision(SignInBackupDecision.RestoreWithoutAsking(info))
        val restoring = viewModel()
        restoring.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()
        assertEquals(CloudOperation.RESTORE, restoring.accountChange.operation)
        assertEquals(false, restoring.accountChange.canRetry)
        restoring.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        advanceUntilIdle()
        coVerify(exactly = 1) { restoreBackupUseCase() }

        // The backup "Overwrite cloud" runs.
        val overwriting = viewModelWithChoice()
        overwriting.onEvent(AccountBackupUiEvent.SelectBackupSide(BackupSide.OVERWRITE_CLOUD))
        overwriting.onEvent(AccountBackupUiEvent.ConfirmBackupSide)
        advanceUntilIdle()
        assertEquals(CloudOperation.BACK_UP, overwriting.accountChange.operation)
        assertEquals(false, overwriting.accountChange.canRetry)
        overwriting.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        advanceUntilIdle()
        coVerify(exactly = 1) { backUpUseCase() }
    }

    @Test
    fun `the session ending while the choice is open closes it and writes nothing`() = runTest(testDispatcher) {
        val viewModel = viewModelWithChoice()

        account.value = null
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 0) { restoreBackupUseCase() }
        coVerify(exactly = 0) { backUpUseCase() }
    }

    @Test
    fun `retrying a failed check decides again without signing in again`() = runTest(testDispatcher) {
        givenSignInSucceeds()
        coEvery { decideSignInBackupUseCase() } returns AppResult.failure(RepositoryError.RequestTimeout)
        val viewModel = viewModel()
        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        givenDecision(SignInBackupDecision.NothingToDo)
        viewModel.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        advanceUntilIdle()

        coVerify(exactly = 2) { decideSignInBackupUseCase() }
        coVerify(exactly = 1) { signInUseCase(any()) }
        assertEquals(
            AccountBackupDialog.AccountChange(
                CloudOperation.SIGN_IN,
                UiText.StringResource(Res.string.account_backup_signed_in_message)
            ),
            viewModel.uiState.value.dialog
        )
    }

    @Test
    fun `retrying a failed restore restores again without deciding again, and a success offers no retry`() =
        runTest(testDispatcher) {
            givenSignInSucceeds()
            givenDecision(SignInBackupDecision.RestoreWithoutAsking(info))
            coEvery { restoreBackupUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
            val viewModel = viewModel()
            viewModel.onEvent(AccountBackupUiEvent.SignIn)
            advanceUntilIdle()
            assertEquals(true, viewModel.accountChange.canRetry)

            coEvery { restoreBackupUseCase() } returns AppResult.success(info)
            viewModel.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
            advanceUntilIdle()

            coVerify(exactly = 2) { restoreBackupUseCase() }
            coVerify(exactly = 1) { decideSignInBackupUseCase() }
            assertEquals(
                AccountBackupDialog.AccountChange(CloudOperation.RESTORE, info.toRestoredUiText(), canRetry = false),
                viewModel.uiState.value.dialog
            )
        }

    @Test
    fun `retrying a failed overwrite backs up again`() = runTest(testDispatcher) {
        coEvery { backUpUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = viewModelWithChoice()
        viewModel.onEvent(AccountBackupUiEvent.SelectBackupSide(BackupSide.OVERWRITE_CLOUD))
        viewModel.onEvent(AccountBackupUiEvent.ConfirmBackupSide)
        advanceUntilIdle()
        assertEquals(true, viewModel.accountChange.canRetry)

        coEvery { backUpUseCase() } returns AppResult.success(info)
        viewModel.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        advanceUntilIdle()

        coVerify(exactly = 2) { backUpUseCase() }
        coVerify(exactly = 0) { restoreBackupUseCase() }
        assertEquals(
            AccountBackupDialog.AccountChange(CloudOperation.BACK_UP, info.toOverwrittenUiText()),
            viewModel.uiState.value.dialog
        )
    }

    @Test
    fun `closing a failure calls nothing more`() = runTest(testDispatcher) {
        givenSignInSucceeds()
        givenDecision(SignInBackupDecision.RestoreWithoutAsking(info))
        coEvery { restoreBackupUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val viewModel = viewModel()
        viewModel.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()

        viewModel.onEvent(AccountBackupUiEvent.DismissDialog)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.dialog)
        coVerify(exactly = 1) { restoreBackupUseCase() }
        coVerify(exactly = 1) { decideSignInBackupUseCase() }
        coVerify(exactly = 1) { signInUseCase(any()) }
    }

    @Test
    fun `a retry with nothing to retry, or while the retry runs, is ignored`() = runTest(testDispatcher) {
        // Nothing to retry: no dialog, then a finished sign-in that worked.
        givenSignInSucceeds()
        val idle = viewModel()
        idle.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        idle.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()
        idle.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        advanceUntilIdle()
        coVerify(exactly = 1) { decideSignInBackupUseCase() }

        // A second tap while the retry runs.
        givenDecision(SignInBackupDecision.RestoreWithoutAsking(info))
        coEvery { restoreBackupUseCase() } returns AppResult.failure(RepositoryError.NoNetwork)
        val retrying = viewModel()
        retrying.onEvent(AccountBackupUiEvent.SignIn)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        coEvery { restoreBackupUseCase() } coAnswers {
            gate.await()
            AppResult.success(info)
        }
        retrying.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        advanceUntilIdle()
        retrying.onEvent(AccountBackupUiEvent.RetrySignInFollowUp)
        advanceUntilIdle()

        coVerify(exactly = 2) { restoreBackupUseCase() }
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(retrying.uiState.value.runningOperation)
    }
}
