package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.domain.backup.AutoBackupAvailability
import com.nikolasguillen.questlog.core.model.Account
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.AuthProvider
import com.nikolasguillen.questlog.core.model.AutoBackupOutcome
import com.nikolasguillen.questlog.core.model.AutoBackupPauseReason
import com.nikolasguillen.questlog.core.model.AutoBackupStatus
import com.nikolasguillen.questlog.core.model.RepositoryError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class AutoBackupCoordinatorTest {

    private val account = Account(id = "uid-1", email = "ada@example.com", providers = setOf(AuthProvider.GOOGLE))
    private val available = MutableStateFlow(true)
    private val availability = object : AutoBackupAvailability {
        override fun observeAvailable() = available
    }
    private val preferences = FakeAutoBackupPreferenceStore(enabled = true)
    private val accounts = FakeAccountRepository(account)
    private val network = FakeNetworkStatusProvider()

    private fun TestScope.repository() = FakeBackupRepository(now = { currentTime })

    private fun TestScope.started(repository: FakeBackupRepository) = AutoBackupCoordinator(
        backupRepository = repository,
        accountRepository = accounts,
        preferenceStore = preferences,
        availability = availability,
        networkStatusProvider = network,
        scope = backgroundScope
    ).also {
        it.start()
        runCurrent()
    }

    private fun TestScope.advance(duration: Duration) {
        advanceTimeBy(duration)
        runCurrent()
    }

    private val AutoBackupCoordinator.status get() = state.value.status

    // ---- activation ----

    private fun TestScope.assertInactiveWhatever(repository: FakeBackupRepository) {
        repository.pending = true
        val coordinator = started(repository)

        repository.invalidate()
        advance(5.minutes)

        assertEquals(AutoBackupStatus.Inactive, coordinator.status)
        assertEquals(0, repository.pendingChecks)
        assertEquals(0, repository.automaticCalls)
    }

    @Test
    fun `nothing runs while automatic backup is unavailable`() = runTest {
        available.value = false
        assertInactiveWhatever(repository())
    }

    @Test
    fun `nothing runs while the switch is off`() = runTest {
        preferences.enabled.value = false
        assertInactiveWhatever(repository())
    }

    @Test
    fun `nothing runs while signed out`() = runTest {
        accounts.account.value = null
        assertInactiveWhatever(repository())
    }

    @Test
    fun `a change already pending when it becomes active is backed up after the quiet window`() = runTest {
        val repository = repository().apply { pending = true }

        val coordinator = started(repository)

        assertEquals(AutoBackupStatus.Pending, coordinator.status)
        advance(4.seconds)
        assertEquals(0, repository.automaticCalls)
        advance(1.seconds)
        assertEquals(listOf(5_000L), repository.automaticCallTimes)
        assertEquals(AutoBackupStatus.UpToDate, coordinator.status)
    }

    @Test
    fun `turning the switch on backs up what changed while it was off`() = runTest {
        preferences.enabled.value = false
        val repository = repository().apply { pending = true }
        val coordinator = started(repository)
        advance(1.minutes)

        preferences.enabled.value = true
        runCurrent()
        advance(5.seconds)

        assertEquals(listOf(65_000L), repository.automaticCallTimes)
        assertEquals(AutoBackupStatus.UpToDate, coordinator.status)
    }

    @Test
    fun `nothing pending when it becomes active is up to date with no attempt`() = runTest {
        val repository = repository()

        val coordinator = started(repository)
        advance(1.minutes)

        assertEquals(AutoBackupStatus.UpToDate, coordinator.status)
        assertEquals(0, repository.automaticCalls)
    }

    @Test
    fun `a write that changes nothing a backup carries starts no backup`() = runTest {
        val repository = repository()
        val coordinator = started(repository)

        repository.invalidate()
        advance(1.minutes)

        assertEquals(2, repository.pendingChecks)
        assertEquals(0, repository.automaticCalls)
        assertEquals(AutoBackupStatus.UpToDate, coordinator.status)
    }

    @Test
    fun `a real change is backed up five seconds later`() = runTest {
        val repository = repository()
        started(repository)
        advance(10.seconds)

        repository.pending = true
        repository.invalidate()
        advance(5.seconds)

        assertEquals(listOf(15_000L), repository.automaticCallTimes)
    }

    // ---- outcomes ----

    @Test
    fun `every outcome leaves the status research R8 gives it`() = runTest {
        val cases = listOf(
            AppResult.success(AutoBackupOutcome.BackedUp(FakeBackupRepository.INFO)) to AutoBackupStatus.UpToDate,
            AppResult.success(AutoBackupOutcome.AlreadyUpToDate) to AutoBackupStatus.UpToDate,
            AppResult.success(AutoBackupOutcome.NothingToBackUp) to
                AutoBackupStatus.Paused(AutoBackupPauseReason.NOTHING_TO_BACK_UP),
            AppResult.success(AutoBackupOutcome.NotPaired) to
                AutoBackupStatus.Paused(AutoBackupPauseReason.ACCOUNT_HAS_OTHER_BACKUP),
            AppResult.failure(RepositoryError.NoNetwork) to AutoBackupStatus.WaitingForConnection,
            AppResult.failure(RepositoryError.RequestTimeout) to AutoBackupStatus.WaitingForConnection,
            AppResult.failure(RepositoryError.NotSignedIn) to AutoBackupStatus.Failed(RepositoryError.NotSignedIn),
            AppResult.failure(RepositoryError.BackupTooLarge) to
                AutoBackupStatus.Failed(RepositoryError.BackupTooLarge),
            AppResult.failure(RepositoryError.Unknown()) to AutoBackupStatus.Failed(RepositoryError.Unknown())
        )
        cases.forEach { (result, expected) ->
            val repository = repository().apply {
                pending = true
                results += result
            }
            val coordinator = started(repository)

            advance(5.seconds)

            assertEquals("after $result", expected, coordinator.status)
        }
    }

    @Test
    fun `a local check that throws is a failure, not a crash`() = runTest {
        val repository = repository().apply { pendingCheckFailure = IllegalStateException("database closed") }

        val coordinator = started(repository)

        val status = coordinator.status
        assertTrue(status is AutoBackupStatus.Failed && status.error is RepositoryError.Unknown)
        assertEquals(0, repository.automaticCalls)
    }

    // ---- start and state ----

    @Test
    fun `starting twice runs one coordinator`() = runTest {
        val repository = repository().apply { pending = true }
        val coordinator = started(repository)

        coordinator.start()
        advance(1.minutes)

        assertEquals(1, repository.pendingChecks)
        assertEquals(1, repository.automaticCalls)
    }

    @Test
    fun `the state mirrors availability, the switch, the consent and the last backup`() = runTest {
        val repository = repository()
        val coordinator = started(repository)

        repository.lastBackup.value = FakeBackupRepository.INFO
        runCurrent()

        with(coordinator.state.value) {
            assertEquals(true, this.available)
            assertEquals(true, enabled)
            assertEquals(true, consentAccepted)
            assertEquals(FakeBackupRepository.INFO, lastBackup)
        }

        preferences.enabled.value = false
        available.value = false
        runCurrent()

        with(coordinator.state.value) {
            assertEquals(false, this.available)
            assertEquals(false, enabled)
            assertEquals(true, consentAccepted)
            assertEquals(AutoBackupStatus.Inactive, status)
        }
    }

    // ---- a new backup record ----

    @Test
    fun `a manual backup that pairs the device clears the pause at once`() = runTest {
        val repository = repository().apply {
            pending = true
            results += AppResult.success(AutoBackupOutcome.NotPaired)
        }
        val coordinator = started(repository)
        advance(5.seconds)
        assertEquals(AutoBackupStatus.Paused(AutoBackupPauseReason.ACCOUNT_HAS_OTHER_BACKUP), coordinator.status)

        // What a manual backup leaves behind: the device's record, and nothing pending against it. No user table is
        // written, so no invalidation arrives.
        repository.pending = false
        repository.lastBackup.value = FakeBackupRepository.INFO
        runCurrent()

        assertEquals(AutoBackupStatus.UpToDate, coordinator.status)
        assertEquals(1, repository.automaticCalls)
    }

    @Test
    fun `the record of its own backup starts no second one`() = runTest {
        val repository = repository().apply {
            pending = true
            recordsBackups = true
        }
        val coordinator = started(repository)

        advance(1.minutes)

        assertEquals(1, repository.automaticCalls)
        assertEquals(AutoBackupStatus.UpToDate, coordinator.status)
    }

    // ---- bursts, the ceiling and overlapping attempts (US2) ----

    /** A real change: the local check will see it. */
    private fun FakeBackupRepository.change() {
        pending = true
        invalidate()
    }

    @Test
    fun `twenty changes two seconds apart make one backup five seconds after the last`() = runTest {
        val repository = repository()
        started(repository)

        repeat(20) { index ->
            if (index > 0) advance(2.seconds)
            repository.change()
            runCurrent()
        }
        advance(5.seconds)
        advance(1.minutes)

        // The last change was at 38 s.
        assertEquals(listOf(43_000L), repository.automaticCallTimes)
    }

    @Test
    fun `an unbroken run of changes is still backed up once a minute`() = runTest {
        val repository = repository()
        started(repository)

        repeat(60) { index ->
            if (index > 0) advance(3.seconds)
            repository.change()
            runCurrent()
        }

        val times = repository.automaticCallTimes
        assertEquals(60_000L, times.first())
        assertTrue("gaps $times", times.zipWithNext().all { (a, b) -> b - a >= 60_000L })
        assertTrue("count $times", times.size in 2..3)
    }

    @Test
    fun `a change during an upload makes exactly one follow-up backup, never two at once`() = runTest {
        val repository = repository().apply {
            pending = true
            attemptDuration = 10.seconds
        }
        started(repository)
        advance(6.seconds)

        repeat(4) {
            repository.change()
            advance(1.seconds)
        }
        advance(1.minutes)

        // The first attempt runs from 5 s to 15 s; the follow-up waits for its own quiet window.
        assertEquals(listOf(5_000L, 20_000L), repository.automaticCallTimes)
        assertEquals(1, repository.maxAttemptsInFlight)
    }

    @Test
    fun `turning the switch off while a change waits cancels the backup`() = runTest {
        val repository = repository().apply { pending = true }
        val coordinator = started(repository)
        advance(3.seconds)

        preferences.enabled.value = false
        advance(1.minutes)

        assertEquals(0, repository.automaticCalls)
        assertEquals(AutoBackupStatus.Inactive, coordinator.status)
    }

    @Test
    fun `turning the switch off during an upload lets it finish and starts no other`() = runTest {
        val repository = repository().apply {
            pending = true
            attemptDuration = 10.seconds
        }
        val coordinator = started(repository)
        advance(6.seconds)

        preferences.enabled.value = false
        runCurrent()
        repository.change()
        advance(1.minutes)

        assertEquals(1, repository.automaticCalls)
        assertEquals(1, repository.completedAttempts)
        assertEquals(AutoBackupStatus.Inactive, coordinator.status)
    }

    @Test
    fun `signing out during an upload cancels it`() = runTest {
        val repository = repository().apply {
            pending = true
            attemptDuration = 10.seconds
        }
        val coordinator = started(repository)
        advance(6.seconds)

        accounts.account.value = null
        advance(1.minutes)

        assertEquals(1, repository.automaticCalls)
        assertEquals(0, repository.completedAttempts)
        assertEquals(AutoBackupStatus.Inactive, coordinator.status)
    }

    // ---- offline and failures (US3) ----

    /** A first attempt that ends in [result], then the connection drops; returns the coordinator. */
    private fun TestScope.failedOnce(repository: FakeBackupRepository, result: AppResult<AutoBackupOutcome>) =
        started(repository.apply {
            pending = true
            results += result
        }).also {
            advance(5.seconds)
            network.online.value = false
            runCurrent()
        }

    @Test
    fun `waiting for the connection backs up within the quiet window once it returns`() = runTest {
        val repository = repository()
        val coordinator = failedOnce(repository, AppResult.failure(RepositoryError.NoNetwork))
        assertEquals(AutoBackupStatus.WaitingForConnection, coordinator.status)
        advance(2.minutes)

        network.online.value = true
        runCurrent()
        advance(5.seconds)

        assertEquals(2, repository.automaticCalls)
        assertEquals(AutoBackupStatus.UpToDate, coordinator.status)
    }

    @Test
    fun `an expired session is not retried when the connection returns`() = runTest {
        val repository = repository()
        val coordinator = failedOnce(repository, AppResult.failure(RepositoryError.NotSignedIn))

        network.online.value = true
        advance(1.minutes)

        assertEquals(1, repository.automaticCalls)
        assertEquals(AutoBackupStatus.Failed(RepositoryError.NotSignedIn), coordinator.status)
    }

    @Test
    fun `a backup too large is not retried when the connection returns`() = runTest {
        val repository = repository()
        failedOnce(repository, AppResult.failure(RepositoryError.BackupTooLarge))

        network.online.value = true
        advance(1.minutes)

        assertEquals(1, repository.automaticCalls)
    }

    @Test
    fun `any other failure is retried once when the connection returns`() = runTest {
        val repository = repository()
        failedOnce(repository, AppResult.failure(RepositoryError.Unknown()))

        network.online.value = true
        advance(1.minutes)

        assertEquals(2, repository.automaticCalls)
    }

    @Test
    fun `the connection returning while up to date starts nothing`() = runTest {
        val repository = repository()
        started(repository)
        network.online.value = false
        runCurrent()

        network.online.value = true
        advance(1.minutes)

        assertEquals(1, repository.pendingChecks)
        assertEquals(0, repository.automaticCalls)
    }

    @Test
    fun `after an expired session the next change does try again`() = runTest {
        val repository = repository()
        failedOnce(repository, AppResult.failure(RepositoryError.NotSignedIn))

        repository.change()
        advance(5.seconds)

        assertEquals(2, repository.automaticCalls)
    }

    @Test
    fun `nothing is retried on a timer`() = runTest {
        val repository = repository()
        failedOnce(repository, AppResult.failure(RepositoryError.NoNetwork))

        advance(10.minutes)

        assertEquals(1, repository.automaticCalls)
    }
}
