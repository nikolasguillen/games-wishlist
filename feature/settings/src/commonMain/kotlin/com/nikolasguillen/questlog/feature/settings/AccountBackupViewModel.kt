package com.nikolasguillen.questlog.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import com.nikolasguillen.questlog.core.model.AutoBackupState
import com.nikolasguillen.questlog.core.model.BackupInfo
import com.nikolasguillen.questlog.core.model.RepositoryError
import com.nikolasguillen.questlog.core.model.SignInBackupDecision
import com.nikolasguillen.questlog.core.ui.mapper.toUiText
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.settings.mapper.toBackUpFailedUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toBackupChoiceUiModel
import com.nikolasguillen.questlog.feature.settings.mapper.toCheckFailedUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toOverwrittenUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toRestoreFailedUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toRestoredUiText
import com.nikolasguillen.questlog.feature.settings.mapper.toUiModel
import com.nikolasguillen.questlog.feature.settings.model.AccountBackupDialog
import com.nikolasguillen.questlog.feature.settings.model.AccountBackupUiEffect
import com.nikolasguillen.questlog.feature.settings.model.AccountBackupUiEvent
import com.nikolasguillen.questlog.feature.settings.model.AccountBackupUiState
import com.nikolasguillen.questlog.feature.settings.model.BackupSide
import com.nikolasguillen.questlog.feature.settings.model.BackupStatusUiModel
import com.nikolasguillen.questlog.feature.settings.model.CloudOperation
import com.nikolasguillen.questlog.feature.settings.resources.Res
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_account_deleted
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_backup_complete
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_restore_complete
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_signed_in_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_signed_out_message
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Instant

private const val MIN_BACKUP_LOADING_MILLIS = 400L

class AccountBackupViewModel(
    private val observeAccountUseCase: ObserveAccountUseCase,
    private val signInUseCase: SignInUseCase,
    getSignInProviderUseCase: GetSignInProviderUseCase,
    private val getBackupInfoUseCase: GetBackupInfoUseCase,
    private val backUpUseCase: BackUpUseCase,
    private val restoreBackupUseCase: RestoreBackupUseCase,
    private val hasLocalUserDataUseCase: HasLocalUserDataUseCase,
    private val signOutUseCase: SignOutUseCase,
    private val deleteAccountUseCase: DeleteAccountUseCase,
    private val observeAutoBackupStateUseCase: ObserveAutoBackupStateUseCase,
    private val setAutoBackupEnabledUseCase: SetAutoBackupEnabledUseCase,
    private val decideSignInBackupUseCase: DecideSignInBackupUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountBackupUiState(signInProvider = getSignInProviderUseCase()))
    internal val uiState: StateFlow<AccountBackupUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<AccountBackupUiEffect>(Channel.BUFFERED)
    internal val uiEffect = _uiEffect.receiveAsFlow()

    // The account whose backup status is on screen, so linking a second method (which emits the account again with
    // more providers) does not read the backup a second time.
    private var loadedForAccountId: String? = null

    // The latest automatic backup state: the section is drawn from it whenever the account changes too.
    private var autoBackupState: AutoBackupState? = null

    // When the backup the card shows was made, so the device's own record replaces it only when it is newer.
    private var shownBackupAt: Instant? = null

    init {
        observeAccount()
        observeAutoBackup()
    }

    internal fun onEvent(event: AccountBackupUiEvent) {
        when (event) {
            AccountBackupUiEvent.SignIn -> signIn()
            AccountBackupUiEvent.BackUp -> backUp()
            AccountBackupUiEvent.ConfirmEmptyBackup -> {
                _uiState.update { it.copy(dialog = null) }
                launchOperation(CloudOperation.BACK_UP) { performBackUp() }
            }

            AccountBackupUiEvent.Restore -> restore()
            AccountBackupUiEvent.ConfirmRestore -> {
                _uiState.update { it.copy(dialog = null) }
                launchOperation(CloudOperation.RESTORE) { performRestore() }
            }

            AccountBackupUiEvent.SignOut -> {
                if (_uiState.value.runningOperation == null) {
                    _uiState.update { it.copy(dialog = AccountBackupDialog.ConfirmSignOut) }
                }
            }

            AccountBackupUiEvent.ConfirmSignOut -> {
                _uiState.update { it.copy(dialog = null) }
                signOut()
            }
            AccountBackupUiEvent.DeleteAccount -> {
                if (_uiState.value.runningOperation == null) {
                    _uiState.update { it.copy(dialog = AccountBackupDialog.ConfirmDeleteAccount) }
                }
            }

            AccountBackupUiEvent.ConfirmDeleteAccount -> {
                _uiState.update { it.copy(dialog = null) }
                launchOperation(CloudOperation.DELETE_ACCOUNT) { performDeleteAccount() }
            }

            // A sign-in, sign-out or account deletion in flight cannot be dismissed: the dialog is its only feedback.
            AccountBackupUiEvent.DismissDialog -> _uiState.update {
                if ((it.dialog as? AccountBackupDialog.AccountChange)?.running == true) it else it.copy(dialog = null)
            }
            AccountBackupUiEvent.Retry -> {
                _uiState.update { it.copy(backup = BackupStatusUiModel.Loading) }
                loadBackupInfo()
            }

            is AccountBackupUiEvent.SetAutoBackupEnabled -> setAutoBackupEnabled(event.enabled)
            AccountBackupUiEvent.ConfirmAutoBackup -> {
                _uiState.update { it.copy(dialog = null) }
                viewModelScope.launch { setAutoBackupEnabledUseCase(true) }
            }

            is AccountBackupUiEvent.SelectBackupSide -> _uiState.update {
                val choice = it.dialog as? AccountBackupDialog.ChooseBackupSide
                if (choice == null) it else it.copy(dialog = choice.copy(selected = event.side))
            }

            AccountBackupUiEvent.ConfirmBackupSide -> confirmBackupSide()
            AccountBackupUiEvent.RetrySignInFollowUp -> retrySignInFollowUp()
        }
    }

    // Writing to the account without asking each time is confirmed once per device; turning it off never asks.
    private fun setAutoBackupEnabled(enabled: Boolean) {
        if (enabled && autoBackupState?.consentAccepted != true) {
            _uiState.update { it.copy(dialog = AccountBackupDialog.ConfirmAutoBackup) }
        } else {
            viewModelScope.launch { setAutoBackupEnabledUseCase(enabled) }
        }
    }

    // Collected for the ViewModel's whole life, like the account: the status moves while the screen is open.
    private fun observeAutoBackup() {
        viewModelScope.launch {
            // The first value is the baseline: only a later backup is news for the card.
            var previousLastBackup: BackupInfo? = null
            var first = true
            observeAutoBackupStateUseCase().collect { autoBackup ->
                autoBackupState = autoBackup
                val newLastBackup = autoBackup.lastBackup.takeIf { !first && it != previousLastBackup }
                first = false
                previousLastBackup = autoBackup.lastBackup
                _uiState.update {
                    it.copy(
                        autoBackup = if (it.account == null) null else autoBackup.toUiModel(),
                        autoBackupAvailable = autoBackup.available
                    )
                }
                newLastBackup?.let(::showIfNewer)
            }
        }
    }

    /**
     * An automatic backup this device just made replaces the time on the card when it is newer than what the card
     * shows, or when the card says there is none. A card still loading, or unreachable, is left to its own read.
     */
    private fun showIfNewer(lastBackup: BackupInfo) {
        val replaces = when (_uiState.value.backup) {
            BackupStatusUiModel.None -> true
            is BackupStatusUiModel.Available -> shownBackupAt.let { it == null || lastBackup.createdAt > it }
            BackupStatusUiModel.Loading, BackupStatusUiModel.Unknown -> false
        }
        if (replaces) showBackup(lastBackup)
    }

    private fun showBackup(info: BackupInfo?) {
        shownBackupAt = info?.createdAt
        _uiState.update { it.copy(backup = info?.toUiModel() ?: BackupStatusUiModel.None) }
    }

    // Collected for the ViewModel's whole life: the account changes when a sign-in finishes, but also when the session
    // is revoked or ended somewhere else.
    private fun observeAccount() {
        viewModelScope.launch {
            observeAccountUseCase().collect { account -> onAccountChanged(account) }
        }
    }

    private fun onAccountChanged(account: Account?) {
        _uiState.update {
            it.copy(
                account = account?.toUiModel(),
                backup = if (account == null) BackupStatusUiModel.Loading else it.backup,
                autoBackup = if (account == null) null else autoBackupState?.toUiModel(),
                // The account going null is what a sign-out looks like, and the dialog reporting it must outlive it.
                dialog = if (account == null && it.dialog !is AccountBackupDialog.AccountChange) null else it.dialog
            )
        }
        if (account == null) {
            loadedForAccountId = null
            shownBackupAt = null
        } else if (account.id != loadedForAccountId) {
            loadedForAccountId = account.id
            loadBackupInfo()
        }
    }

    // The skeleton stays up for at least MIN_BACKUP_LOADING_MILLIS: a backup that arrives sooner would otherwise show
    // it for a few frames and swap it out, which reads as a flicker.
    private fun loadBackupInfo() {
        viewModelScope.launch {
            val minimumLoading = launch { delay(MIN_BACKUP_LOADING_MILLIS) }
            val result = getBackupInfoUseCase()
            minimumLoading.join()
            when (result) {
                is AppResult.Success -> showBackup(result.data)

                // Unreachable is a state the card shows with a retry, not a message on top of it.
                is AppResult.Failure -> _uiState.update { it.copy(backup = BackupStatusUiModel.Unknown) }
            }
        }
    }

    // The dialog opens once the user has picked in the provider's sheet, so it never sits behind it. Until then the
    // sign-in button's own spinner shows. A closed sheet is the user's own choice and says nothing; any other end is
    // reported in the dialog. A successful sign-in goes on to the backup within the same operation, so the dialog keeps
    // running and no other cloud action can start in between.
    private fun signIn() {
        launchOperation(CloudOperation.SIGN_IN) {
            val result = signInUseCase(onAccountPicked = {
                _uiState.update { it.copy(dialog = AccountBackupDialog.AccountChange(CloudOperation.SIGN_IN)) }
            })
            when (result) {
                is AppResult.Success -> followUpSignIn()

                is AppResult.Failure ->
                    if (result.error == RepositoryError.SignInCancelled) {
                        _uiState.update { it.copy(dialog = null) }
                    } else {
                        finishAccountChange(CloudOperation.SIGN_IN, result.error.toUiText())
                    }
            }
        }
    }

    // Only a sign-in made on this screen gets here. An account already signed in when the screen opens, or signed in
    // somewhere else, arrives through onAccountChanged, and neither those nor a sign-out or an account deletion ever
    // touch the backup on their own.
    private suspend fun followUpSignIn() {
        when (val result = decideSignInBackupUseCase()) {
            is AppResult.Failure -> finishAccountChange(
                CloudOperation.SIGN_IN,
                result.error.toCheckFailedUiText(),
                canRetry = result.error.isRetryable()
            )

            is AppResult.Success -> when (val decision = result.data) {
                SignInBackupDecision.NothingToDo -> finishSignIn()
                is SignInBackupDecision.RestoreWithoutAsking -> restoreAfterSignIn()
                // Nothing is written on either side until the choice is confirmed (ConfirmBackupSide), and closing it
                // writes nothing at all. The sign-in ends here, so the dialog waits with no operation running.
                is SignInBackupDecision.AskUser -> _uiState.update {
                    it.copy(dialog = AccountBackupDialog.ChooseBackupSide(decision.toBackupChoiceUiModel()))
                }
            }
        }
    }

    // The choice is the confirmation: neither ConfirmRestore nor ConfirmEmptyBackup follows it, and the outcome is
    // reported in the same dialog as the sign-in's.
    private fun confirmBackupSide() {
        val choice = _uiState.value.dialog as? AccountBackupDialog.ChooseBackupSide ?: return
        when (choice.selected) {
            BackupSide.ALIGN_TO_CLOUD -> launchOperation(
                CloudOperation.RESTORE,
                AccountBackupDialog.AccountChange(CloudOperation.RESTORE)
            ) { restoreAfterSignIn() }

            BackupSide.OVERWRITE_CLOUD -> launchOperation(
                CloudOperation.BACK_UP,
                AccountBackupDialog.AccountChange(CloudOperation.BACK_UP)
            ) { overwriteCloud() }
        }
    }

    private fun finishSignIn() {
        finishAccountChange(CloudOperation.SIGN_IN, UiText.StringResource(Res.string.account_backup_signed_in_message))
    }

    // Either the decision found nothing on the device to lose, or the user chose "Align to cloud": there is no
    // ConfirmRestore and no second local check. The outcome stays in the dialog rather than a snackbar: it is the end
    // of the sign-in the user started.
    private suspend fun restoreAfterSignIn() {
        _uiState.update { it.copy(dialog = AccountBackupDialog.AccountChange(CloudOperation.RESTORE)) }
        when (val result = restoreBackupUseCase()) {
            is AppResult.Success -> {
                showBackup(result.data)
                finishAccountChange(CloudOperation.RESTORE, result.data.toRestoredUiText())
            }

            is AppResult.Failure -> finishAccountChange(
                CloudOperation.RESTORE,
                result.error.toRestoreFailedUiText(),
                canRetry = result.error.isRetryable()
            )
        }
    }

    private suspend fun overwriteCloud() {
        when (val result = backUpUseCase()) {
            is AppResult.Success -> {
                showBackup(result.data)
                finishAccountChange(CloudOperation.BACK_UP, result.data.toOverwrittenUiText())
            }

            is AppResult.Failure -> finishAccountChange(
                CloudOperation.BACK_UP,
                result.error.toBackUpFailedUiText(),
                canRetry = result.error.isRetryable()
            )
        }
    }

    // Runs again only the step that failed, so a retry never asks the provider's sheet for a second sign-in, and a
    // failed restore is not decided again. Nothing has been written by the failed step, so repeating it is safe.
    private fun retrySignInFollowUp() {
        val failed = _uiState.value.dialog as? AccountBackupDialog.AccountChange ?: return
        if (!failed.canRetry || failed.outcome == null) return
        val operation = failed.operation
        launchOperation(operation, AccountBackupDialog.AccountChange(operation)) {
            when (operation) {
                CloudOperation.SIGN_IN -> followUpSignIn()
                CloudOperation.RESTORE -> restoreAfterSignIn()
                CloudOperation.BACK_UP -> overwriteCloud()
                // Never retryable: their failures are reported without canRetry.
                CloudOperation.SIGN_OUT, CloudOperation.DELETE_ACCOUNT -> Unit
            }
        }
    }

    // An expired session is fixed only by a new sign-in, so a retry would fail the same way forever. The dialog also
    // outlives the account going null, and would otherwise offer Retry on a signed-out screen.
    private fun RepositoryError.isRetryable(): Boolean = this != RepositoryError.NotSignedIn

    // The busy flag is raised before the local-data check, so a second tap during that check is ignored too.
    private fun backUp() {
        launchOperation(CloudOperation.BACK_UP) {
            if (hasLocalUserDataUseCase()) {
                performBackUp()
            } else {
                _uiState.update { it.copy(dialog = AccountBackupDialog.ConfirmEmptyBackup) }
            }
        }
    }

    // Like backing up: the busy flag is raised before the local-data check. An empty device has nothing to lose, so it
    // restores without asking.
    private fun restore() {
        launchOperation(CloudOperation.RESTORE) {
            if (hasLocalUserDataUseCase()) {
                _uiState.update { it.copy(dialog = AccountBackupDialog.ConfirmRestore) }
            } else {
                performRestore()
            }
        }
    }

    private fun signOut() {
        launchOperation(CloudOperation.SIGN_OUT, AccountBackupDialog.AccountChange(CloudOperation.SIGN_OUT)) {
            val outcome = when (val result = signOutUseCase()) {
                is AppResult.Success -> UiText.StringResource(Res.string.account_backup_signed_out_message)
                is AppResult.Failure -> result.error.toUiText()
            }
            finishAccountChange(CloudOperation.SIGN_OUT, outcome)
        }
    }

    private fun finishAccountChange(operation: CloudOperation, outcome: UiText, canRetry: Boolean = false) {
        _uiState.update { it.copy(dialog = AccountBackupDialog.AccountChange(operation, outcome, canRetry)) }
    }

    // The use case signs in again, deletes the backup and then the account. Like a sign-in, the dialog opens once the
    // user has picked in the provider's sheet, and a closed sheet says nothing. A failure on the way leaves the user
    // signed in with the screen usable, and the backup card shows what is left.
    private suspend fun performDeleteAccount() {
        val result = deleteAccountUseCase(onAccountPicked = {
            _uiState.update { it.copy(dialog = AccountBackupDialog.AccountChange(CloudOperation.DELETE_ACCOUNT)) }
        })
        when (result) {
            is AppResult.Success -> finishAccountChange(
                CloudOperation.DELETE_ACCOUNT,
                UiText.StringResource(Res.string.account_backup_account_deleted)
            )

            is AppResult.Failure -> {
                if (result.error == RepositoryError.SignInCancelled) {
                    _uiState.update { it.copy(dialog = null) }
                } else {
                    finishAccountChange(CloudOperation.DELETE_ACCOUNT, result.error.toUiText())
                }
                // The backup may be gone even though the account is not: read what is there now.
                loadBackupInfo()
            }
        }
    }

    private suspend fun performRestore() {
        when (val result = restoreBackupUseCase()) {
            is AppResult.Success -> {
                showBackup(result.data)
                _uiEffect.send(
                    AccountBackupUiEffect.ShowMessage(UiText.StringResource(Res.string.account_backup_restore_complete))
                )
            }

            is AppResult.Failure -> showFailure(result.error)
        }
    }

    private suspend fun performBackUp() {
        when (val result = backUpUseCase()) {
            is AppResult.Success -> {
                showBackup(result.data)
                _uiEffect.send(
                    AccountBackupUiEffect.ShowMessage(UiText.StringResource(Res.string.account_backup_backup_complete))
                )
            }

            is AppResult.Failure -> showFailure(result.error)
        }
    }

    // A closed sign-in sheet is the user's own choice, so it says nothing. A NotSignedIn failure is shown like any
    // other; the observed account then emits null and the screen goes back to its signed-out state.
    private suspend fun showFailure(error: RepositoryError) {
        if (error == RepositoryError.SignInCancelled) return
        _uiEffect.send(AccountBackupUiEffect.ShowMessage(error.toUiText()))
    }

    // One cloud action at a time. The flag is set before the coroutine starts and cleared in a finally, so a second
    // event is ignored while one runs and a cancellation never leaves the screen stuck busy.
    private fun launchOperation(
        operation: CloudOperation,
        dialog: AccountBackupDialog? = null,
        block: suspend () -> Unit
    ) {
        if (_uiState.value.runningOperation != null) return
        _uiState.update { it.copy(runningOperation = operation, dialog = dialog ?: it.dialog) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _uiState.update { it.copy(runningOperation = null) }
            }
        }
    }
}
