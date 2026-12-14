package com.nikolasguillen.questlog.core.model

/** Where the automatic backup stands, as the account screen shows it. Never surfaced anywhere else. */
sealed interface AutoBackupStatus {
    /** Unavailable in this build, switched off, or signed out. */
    data object Inactive : AutoBackupStatus

    /** Active, and the first local comparison with the last backup has not finished yet. */
    data object Checking : AutoBackupStatus

    /** The device's data matches the last backup or restore for the signed-in account. */
    data object UpToDate : AutoBackupStatus

    /** A change is waiting for the quiet window (or the maximum wait) before it is backed up. */
    data object Pending : AutoBackupStatus

    /** A backup is being written. */
    data object Saving : AutoBackupStatus

    /** The last attempt could not reach the server; it runs again when the connection returns. */
    data object WaitingForConnection : AutoBackupStatus

    /**
     * The automatic backup refused to write, by design.
     *
     * @property reason why it refused.
     */
    data class Paused(val reason: AutoBackupPauseReason) : AutoBackupStatus

    /**
     * The last attempt failed for a reason other than the connection.
     *
     * @property error the failure; [RepositoryError.NotSignedIn] means the session expired.
     */
    data class Failed(val error: RepositoryError) : AutoBackupStatus
}
