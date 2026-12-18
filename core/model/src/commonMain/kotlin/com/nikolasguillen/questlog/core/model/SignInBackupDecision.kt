package com.nikolasguillen.questlog.core.model

/**
 * What a sign-in from Account & backup does with the account's backup. The cases are checked in the order they are
 * declared: the first that applies wins.
 */
sealed interface SignInBackupDecision {
    /** The account has no backup, or the device is already paired with it: the sign-in ends there, as before. */
    data object NothingToDo : SignInBackupDecision

    /**
     * The account has a backup the device is not paired with, and the device holds no user data: there is nothing to
     * lose, so the backup is restored without a question.
     *
     * @property cloud what the backup holds.
     */
    data class RestoreWithoutAsking(val cloud: BackupInfo) : SignInBackupDecision

    /**
     * The account has a backup the device is not paired with, and the device holds user data too: only one side can be
     * kept, so the user chooses which.
     *
     * @property local what the device holds.
     * @property cloud what the backup holds.
     */
    data class AskUser(val local: LocalDataSummary, val cloud: BackupInfo) : SignInBackupDecision
}
