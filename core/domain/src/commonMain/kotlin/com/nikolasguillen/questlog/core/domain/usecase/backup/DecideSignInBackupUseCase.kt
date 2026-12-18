package com.nikolasguillen.questlog.core.domain.usecase.backup

import com.nikolasguillen.questlog.core.domain.repository.BackupRepository
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.SignInBackupDecision

/**
 * What a sign-in from Account & backup does with the account's backup. Only that sign-in asks: an account already
 * signed in when the screen opens, or signed in from the welcome flow, never does.
 *
 * A device already paired with the account is never asked, whatever either side holds: it made or restored a backup
 * for this account, so the two are already together, and from there the last backup wins, as the manual and the
 * automatic backup already agree.
 */
class DecideSignInBackupUseCase(
    private val backupRepository: BackupRepository
) {
    suspend operator fun invoke(): AppResult<SignInBackupDecision> =
        backupRepository.compareWithCloud().map { comparison ->
            val cloud = comparison.cloud
            when {
                cloud == null -> SignInBackupDecision.NothingToDo
                comparison.pairedWithAccount -> SignInBackupDecision.NothingToDo
                !comparison.local.hasUserData -> SignInBackupDecision.RestoreWithoutAsking(cloud)
                else -> SignInBackupDecision.AskUser(local = comparison.local, cloud = cloud)
            }
        }
}
