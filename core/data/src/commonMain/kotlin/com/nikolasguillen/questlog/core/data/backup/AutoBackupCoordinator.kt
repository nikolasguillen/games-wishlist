package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.common.NetworkStatusProvider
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
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Backs up the user's data a few seconds after it changes, for as long as the app process lives. It is active only
 * while automatic backup is available, switched on and an account is signed in.
 *
 * Every trigger (becoming active, a write to the user's tables, a new backup record for this device, the connection
 * returning after a failure it can fix) runs a cheap local check first. Only a real difference
 * from the last backup opens the quiet window: it closes [AUTO_BACKUP_QUIET_WINDOW] after the last trigger, but never
 * later than [AUTO_BACKUP_MAX_WAIT] after it opened. Only then is [BackupRepository.backUpAutomatically] called, which
 * decides under its lock whether writing is safe. Attempts run one at a time: a trigger that arrives during one waits
 * in a conflated channel and becomes one follow-up check.
 *
 * An attempt runs in [scope], not in the branch that started it, so turning the switch or the availability off only
 * drops a waiting window and lets an upload already under way finish (FR-020). Signing out, or another account, cancels
 * the upload too: the previous manifest, and so the previous backup, stays intact (research R11).
 *
 * It never shows anything (FR-012) and never throws: the account screen reads [state], nothing else does.
 */
internal class AutoBackupCoordinator(
    private val backupRepository: BackupRepository,
    private val accountRepository: AccountRepository,
    private val preferenceStore: AutoBackupPreferenceStore,
    private val availability: AutoBackupAvailability,
    private val networkStatusProvider: NetworkStatusProvider,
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

    // Only touched from the activation collector and the branch it runs, which never run at the same time.
    private var runningAttempt: Deferred<AppResult<AutoBackupOutcome>>? = null
    private var activeAccountId: String? = null

    override fun start() {
        if (!startGuard.tryLock()) return
        scope.launch { publishState() }
        scope.launch {
            combine(
                availability.observeAvailable(),
                preferenceStore.observeAutoBackupEnabled(),
                accountRepository.observeAccount().map { it?.id }
            ) { available, enabled, accountId -> accountId to (available && enabled) }
                .distinctUntilChanged()
                // Any change cancels whatever the previous branch was waiting for, but not its upload: see the class
                // KDoc.
                .collectLatest { (accountId, switchedOn) ->
                    if (accountId != activeAccountId) runningAttempt?.cancel()
                    activeAccountId = accountId
                    if (accountId != null && switchedOn) runWhileActive() else status.value = AutoBackupStatus.Inactive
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
        // A manual backup or a restore writes only the device's record, which the invalidations leave out on purpose.
        // Without this, a status they made stale (Paused, after the device was paired) would stay until the next
        // change. The current record is skipped: becoming active has already sent a trigger.
        launch { backupRepository.observeLastBackup().drop(1).collect { triggers.trySend(Unit) } }
        launch {
            var wasOnline: Boolean? = null
            networkStatusProvider.isOnline.collect { online ->
                if (wasOnline == false && online && status.value.retriesWhenOnline()) triggers.trySend(Unit)
                wasOnline = online
            }
        }

        for (trigger in triggers) {
            if (!checkPending()) continue
            status.value = AutoBackupStatus.Pending
            awaitQuietWindow(triggers)
            // An upload left running by a previous branch finishes first, so two never overlap.
            runningAttempt?.join()
            status.value = AutoBackupStatus.Saving
            val upload = scope.async { attempt() }.also { runningAttempt = it }
            status.value = upload.await().toStatus()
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

    /**
     * Returns once no trigger has arrived for [AUTO_BACKUP_QUIET_WINDOW], or [AUTO_BACKUP_MAX_WAIT] after it was
     * called, whichever comes first. Not `Flow.debounce`: that has no maximum, so an unbroken run would never be backed
     * up.
     */
    private suspend fun awaitQuietWindow(triggers: Channel<Unit>) {
        withTimeoutOrNull(AUTO_BACKUP_MAX_WAIT) {
            while (withTimeoutOrNull(AUTO_BACKUP_QUIET_WINDOW) { triggers.receive() } != null) Unit
        }
    }

    private suspend fun attempt(): AppResult<AutoBackupOutcome> = try {
        backupRepository.backUpAutomatically()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppResult.failure(e.toRepositoryError())
    }

    /**
     * Whether the connection returning is worth a new attempt (research R8, FR-014). There is no timer anywhere, so a
     * failure retrying cannot fix never loops; the next change or the next start is always a retry.
     * - `WaitingForConnection` → yes: the connection was the problem.
     * - `Failed(NotSignedIn)` → no: the session expired, and only signing in again fixes it.
     * - `Failed(BackupTooLarge)` → no: the collection has to shrink first.
     * - `Failed(anything else)` → yes, once: it may have been the connection in another form.
     * - every other status → no: nothing failed, or an attempt is already on its way.
     */
    private fun AutoBackupStatus.retriesWhenOnline(): Boolean = when (this) {
        AutoBackupStatus.WaitingForConnection -> true
        is AutoBackupStatus.Failed -> error != RepositoryError.NotSignedIn && error != RepositoryError.BackupTooLarge
        AutoBackupStatus.Inactive, AutoBackupStatus.Checking, AutoBackupStatus.UpToDate, AutoBackupStatus.Pending,
        AutoBackupStatus.Saving, is AutoBackupStatus.Paused -> false
    }

    /**
     * The status each outcome leaves behind (research R8):
     * - `BackedUp`, `AlreadyUpToDate` → `UpToDate`.
     * - `NothingToBackUp`, `NotPaired` → `Paused`, retried on the next change.
     * - `NoNetwork`, `RequestTimeout` → `WaitingForConnection`, retried when the connection returns, on the next change
     *   or at the next start.
     * - any other failure → `Failed(error)`, retried on the next change or at the next start, and when the connection
     *   returns unless [retriesWhenOnline] says otherwise.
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
