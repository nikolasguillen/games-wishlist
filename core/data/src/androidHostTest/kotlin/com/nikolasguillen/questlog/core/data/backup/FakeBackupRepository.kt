package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.domain.repository.BackupRepository
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.AutoBackupOutcome
import com.nikolasguillen.questlog.core.model.BackupComparison
import com.nikolasguillen.questlog.core.model.BackupInfo
import com.nikolasguillen.questlog.core.model.LocalDataSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * A hand-written [BackupRepository] for the coordinator: [invalidate] stands for a write to the user's tables,
 * [pending] is what the local check answers, and [results] are handed out by successive automatic backups (a backup
 * succeeds when the queue is empty). A success clears [pending], as the real record would. [attemptDuration] keeps an
 * attempt busy in virtual time, [pendingCheckFailure] makes the local check throw, and [automaticCallTimes] records
 * when each attempt started, by [now]. With [recordsBackups] a successful backup also writes a new [lastBackup], as the
 * real record would. [comparison] is what [compareWithCloud] answers; the coordinator never asks.
 */
class FakeBackupRepository(private val now: () -> Long) : BackupRepository {
    val invalidations = MutableSharedFlow<Unit>(extraBufferCapacity = 64)
    val lastBackup = MutableStateFlow<BackupInfo?>(null)
    var pending = false
        set(value) {
            field = value
            pendingWrites++
        }
    private var pendingWrites = 0
    val results = ArrayDeque<AppResult<AutoBackupOutcome>>()
    var attemptDuration: Duration = Duration.ZERO
    var pendingCheckFailure: Throwable? = null
    var recordsBackups = false
    var comparison: AppResult<BackupComparison> = AppResult.success(
        BackupComparison(
            cloud = null,
            pairedWithAccount = false,
            local = LocalDataSummary(gameCount = 0, listCount = 1, ownedPlatformCount = 0, hasUserData = false)
        )
    )

    val automaticCallTimes = mutableListOf<Long>()
    var pendingChecks = 0
        private set
    var attemptsInFlight = 0
        private set
    var maxAttemptsInFlight = 0
        private set
    var completedAttempts = 0
        private set

    val automaticCalls get() = automaticCallTimes.size

    fun invalidate() {
        invalidations.tryEmit(Unit)
    }

    override suspend fun backUpAutomatically(): AppResult<AutoBackupOutcome> {
        automaticCallTimes += now()
        attemptsInFlight++
        maxAttemptsInFlight = maxOf(maxAttemptsInFlight, attemptsInFlight)
        val writesBefore = pendingWrites
        try {
            delay(attemptDuration)
            val result = results.removeFirstOrNull() ?: AppResult.success(AutoBackupOutcome.BackedUp(INFO))
            val data = (result as? AppResult.Success)?.data
            // Like the real record, which holds the fingerprint of what was uploaded: a change made during the attempt
            // is still pending after it.
            val changedMeanwhile = pendingWrites != writesBefore
            val succeeded = data is AutoBackupOutcome.BackedUp || data == AutoBackupOutcome.AlreadyUpToDate
            if (succeeded && !changedMeanwhile) pending = false
            if (recordsBackups && data is AutoBackupOutcome.BackedUp) {
                lastBackup.value = data.info.copy(createdAt = Instant.fromEpochMilliseconds(now()))
            }
            completedAttempts++
            return result
        } finally {
            attemptsInFlight--
        }
    }

    override suspend fun hasPendingChanges(): Boolean {
        pendingChecks++
        pendingCheckFailure?.let { throw it }
        return pending
    }

    override fun observeLastBackup(): Flow<BackupInfo?> = lastBackup

    override fun observeUserDataInvalidations(): Flow<Unit> = invalidations

    override suspend fun getBackupInfo(): AppResult<BackupInfo?> = throw NotImplementedError()
    override suspend fun backUp(): AppResult<BackupInfo> = throw NotImplementedError()
    override suspend fun restore(): AppResult<BackupInfo> = throw NotImplementedError()
    override suspend fun hasLocalUserData(): Boolean = throw NotImplementedError()
    override suspend fun compareWithCloud(): AppResult<BackupComparison> = comparison
    override suspend fun deleteBackup(): AppResult<Unit> = throw NotImplementedError()

    companion object {
        val INFO = BackupInfo(
            createdAt = Instant.fromEpochMilliseconds(1_750_000_000_000L),
            listCount = 2,
            gameCount = 3
        )
    }
}
