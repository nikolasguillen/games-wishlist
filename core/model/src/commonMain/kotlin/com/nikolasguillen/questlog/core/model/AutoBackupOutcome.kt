package com.nikolasguillen.questlog.core.model

/**
 * What an automatic backup attempt did when it did not fail. Failures travel as `AppResult.Failure`, as everywhere
 * else.
 */
sealed interface AutoBackupOutcome {
    /**
     * A new backup was written and the device is now paired with the account.
     *
     * @property info what the new backup holds.
     */
    data class BackedUp(val info: BackupInfo) : AutoBackupOutcome

    /** The device's data already matches the last backup or restore for this account, so nothing was written. */
    data object AlreadyUpToDate : AutoBackupOutcome

    /** The device holds nothing a backup covers, so nothing was written. */
    data object NothingToBackUp : AutoBackupOutcome

    /** The account has a backup this device was never paired with, so nothing was written. */
    data object NotPaired : AutoBackupOutcome
}
