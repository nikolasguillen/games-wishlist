package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.data.repository.toRepositoryError
import com.nikolasguillen.questlog.core.domain.backup.AutoBackupAvailability
import com.nikolasguillen.questlog.core.domain.backup.AutoBackupController
import com.nikolasguillen.questlog.core.domain.repository.AccountRepository
import com.nikolasguillen.questlog.core.domain.repository.BackupRepository
import com.nikolasguillen.questlog.core.domain.settings.AutoBackupPreferenceStore
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.AutoBackupOutcome
import com.nikolasguillen.questlog.core.model.AutoBackupPauseReason
import com.nikolasguillen.questlog.core.model.AutoBackupState
import com.nikolasguillen.questlog.core.model.AutoBackupStatus
import com.nikolasguillen.questlog.core.model.RepositoryError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Backs up the user's data a few seconds after it changes, for as long as the app process lives. It is active only
 * while automatic backup is available, switched on and an account is signed in.
 *
 * Every trigger (becoming active, a write to the user's tables) runs a cheap local check first. Only a real difference
 * from the last backup opens the quiet window, and only the end of the window calls
 * [BackupRepository.backUpAutomatically], which decides under its lock whether writing is safe. Attempts run one at a
 * time: a trigger that arrives during one waits in a conflated channel and becomes one follow-up check.
 *
 * It never shows anything (FR-012) and never throws: the account screen reads [state], nothing else does.
 */
internal class AutoBackupCoordinator(
    private val backupRepository: BackupRepository,
    private val accountRepository: AccountRepository,
    private val preferenceStore: AutoBackupPreferenceStore,
    private val availability: AutoBackupAvailability,
    private val scope: CoroutineScope
) : AutoBackupController {

    private val status = MutableStateFlow<AutoBackupStatus>(AutoBackupStatus.Inactive)

    private val _state = MutableStateFlow(
        AutoBackupState(
            available = false,
            enabled = false,
            consentAccepted = false,
            status = AutoBackupStatus.Inactive,
            lastBackup = null
        )
    )
    override val state: StateFlow<AutoBackupState> = _state.asStateFlow()

    // Taken once and never released: tryLock is the atomic "first caller wins" that start() needs.
    private val startGuard = Mutex()

    override fun start() {
        if (!startGuard.tryLock()) return
        scope.launch { publishState() }
        scope.launch {
            combine(
                availability.observeAvailable(),
                preferenceStore.observeAutoBackupEnabled(),
                accountRepository.observeAccount().map { it?.id }
            ) { available, enabled, accountId -> accountId.takeIf { available && enabled } }
                .distinctUntilChanged()
                // Becoming inactive, or another account, cancels whatever the previous branch was waiting for.
                .collectLatest { accountId ->
                    if (accountId == null) status.value = AutoBackupStatus.Inactive else runWhileActive()
                }
        }
    }

    private suspend fun publishState() {
        combine(
            availability.observeAvailable(),
            preferenceStore.observeAutoBackupEnabled(),
            preferenceStore.observeConsentAccepted(),
            status,
            backupRepository.observeLastBackup()
        ) { available, enabled, consent, status, lastBackup ->
            AutoBackupState(
                available = available,
                enabled = enabled,
                consentAccepted = consent,
                status = status,
                lastBackup = lastBackup
            )
        }.collect { _state.value = it }
    }

    private suspend fun runWhileActive() = coroutineScope {
        status.value = AutoBackupStatus.Checking
        val triggers = Channel<Unit>(Channel.CONFLATED)
        // Becoming active is a trigger: a change made while inactive, or before the app was closed, is still pending.
        triggers.trySend(Unit)
        launch { backupRepository.observeUserDataInvalidations().collect { triggers.trySend(Unit) } }

        for (trigger in triggers) {
            if (!checkPending()) continue
            status.value = AutoBackupStatus.Pending
            awaitQuietWindow(triggers)
            status.value = AutoBackupStatus.Saving
            status.value = attempt().toStatus()
        }
    }

    /** The local comparison with the last backup. `false` means nothing to do, and the status says why. */
    private suspend fun checkPending(): Boolean = try {
        backupRepository.hasPendingChanges().also { pending ->
            if (!pending) status.value = AutoBackupStatus.UpToDate
        }
    } catch (e: Exception) {
        status.value = AutoBackupStatus.Failed(e.toRepositoryError())
        false
    }

    /** Returns once no trigger has arrived for [AUTO_BACKUP_QUIET_WINDOW]. */
    private suspend fun awaitQuietWindow(triggers: Channel<Unit>) {
        while (withTimeoutOrNull(AUTO_BACKUP_QUIET_WINDOW) { triggers.receive() } != null) Unit
    }

    private suspend fun attempt(): AppResult<AutoBackupOutcome> = try {
        backupRepository.backUpAutomatically()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppResult.failure(e.toRepositoryError())
    }

    /**
     * The status each outcome leaves behind (research R8):
     * - `BackedUp`, `AlreadyUpToDate` → `UpToDate`.
     * - `NothingToBackUp`, `NotPaired` → `Paused`, retried on the next change.
     * - `NoNetwork`, `RequestTimeout` → `WaitingForConnection`, retried on the next change or start.
     * - any other failure → `Failed(error)`, retried on the next change or start.
     */
    private fun AppResult<AutoBackupOutcome>.toStatus(): AutoBackupStatus = when (this) {
        is AppResult.Success -> when (data) {
            is AutoBackupOutcome.BackedUp, AutoBackupOutcome.AlreadyUpToDate -> AutoBackupStatus.UpToDate
            AutoBackupOutcome.NothingToBackUp -> AutoBackupStatus.Paused(AutoBackupPauseReason.NOTHING_TO_BACK_UP)
            AutoBackupOutcome.NotPaired -> AutoBackupStatus.Paused(AutoBackupPauseReason.ACCOUNT_HAS_OTHER_BACKUP)
        }
        is AppResult.Failure -> when (error) {
            RepositoryError.NoNetwork, RepositoryError.RequestTimeout -> AutoBackupStatus.WaitingForConnection
            else -> AutoBackupStatus.Failed(error)
        }
    }
}
