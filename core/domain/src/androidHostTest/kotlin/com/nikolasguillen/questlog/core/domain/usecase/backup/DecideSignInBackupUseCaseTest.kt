package com.nikolasguillen.questlog.core.domain.usecase.backup

import com.nikolasguillen.questlog.core.domain.repository.BackupRepository
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.BackupComparison
import com.nikolasguillen.questlog.core.model.BackupInfo
import com.nikolasguillen.questlog.core.model.LocalDataSummary
import com.nikolasguillen.questlog.core.model.RepositoryError
import com.nikolasguillen.questlog.core.model.SignInBackupDecision
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Instant

/**
 * Covers [DecideSignInBackupUseCase]: no backup or a paired device does nothing, an empty device restores without a
 * question, a device with data asks, in that order, and a failure to compare is passed through unchanged.
 */
class DecideSignInBackupUseCaseTest {

    private val backupRepository = mockk<BackupRepository>()

    private val useCase = DecideSignInBackupUseCase(backupRepository)

    private val cloud =
        BackupInfo(createdAt = Instant.fromEpochMilliseconds(1_750_000_000_000L), listCount = 4, gameCount = 30)
    private val withData = LocalDataSummary(gameCount = 12, listCount = 3, ownedPlatformCount = 2, hasUserData = true)
    private val empty = LocalDataSummary(gameCount = 0, listCount = 1, ownedPlatformCount = 0, hasUserData = false)

    private suspend fun decide(
        cloud: BackupInfo?,
        paired: Boolean,
        local: LocalDataSummary
    ): AppResult<SignInBackupDecision> {
        coEvery { backupRepository.compareWithCloud() } returns
                AppResult.success(BackupComparison(cloud = cloud, pairedWithAccount = paired, local = local))
        return useCase()
    }

    @Test
    fun `no backup does nothing whatever the device holds and whatever the pairing`() = runTest {
        for (local in listOf(withData, empty)) {
            for (paired in listOf(true, false)) {
                assertEquals(
                    "local=$local paired=$paired",
                    AppResult.success(SignInBackupDecision.NothingToDo),
                    decide(cloud = null, paired = paired, local = local)
                )
            }
        }
    }

    @Test
    fun `a backup the device is paired with does nothing, with data and without`() = runTest {
        for (local in listOf(withData, empty)) {
            assertEquals(
                "local=$local",
                AppResult.success(SignInBackupDecision.NothingToDo),
                decide(cloud = cloud, paired = true, local = local)
            )
        }
    }

    @Test
    fun `an unpaired backup on an empty device is restored without asking`() = runTest {
        assertEquals(
            AppResult.success(SignInBackupDecision.RestoreWithoutAsking(cloud)),
            decide(cloud = cloud, paired = false, local = empty)
        )
    }

    @Test
    fun `an unpaired backup on a device with data asks, carrying both sides unchanged`() = runTest {
        assertEquals(
            AppResult.success(SignInBackupDecision.AskUser(local = withData, cloud = cloud)),
            decide(cloud = cloud, paired = false, local = withData)
        )
    }

    @Test
    fun `a failure to compare is passed through`() = runTest {
        coEvery { backupRepository.compareWithCloud() } returns AppResult.failure(RepositoryError.NoNetwork)

        assertEquals(AppResult.failure(RepositoryError.NoNetwork), useCase())
    }
}
