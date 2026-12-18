package com.nikolasguillen.questlog.feature.settings.model

internal sealed interface AccountBackupUiEvent {
    data object SignIn : AccountBackupUiEvent
    data object BackUp : AccountBackupUiEvent
    data object Restore : AccountBackupUiEvent
    data object ConfirmRestore : AccountBackupUiEvent
    data object ConfirmEmptyBackup : AccountBackupUiEvent

    /** Asks for the confirmation; nobody is signed out until [ConfirmSignOut]. */
    data object SignOut : AccountBackupUiEvent
    data object ConfirmSignOut : AccountBackupUiEvent

    /** Asks for the confirmation; nothing is deleted until [ConfirmDeleteAccount]. */
    data object DeleteAccount : AccountBackupUiEvent
    data object ConfirmDeleteAccount : AccountBackupUiEvent
    data object DismissDialog : AccountBackupUiEvent

    /** Reads the backup's status again, after it could not be reached. */
    data object Retry : AccountBackupUiEvent

    /** The automatic backup switch was flipped. Turning it on the first time asks first: see [ConfirmAutoBackup]. */
    data class SetAutoBackupEnabled(val enabled: Boolean) : AccountBackupUiEvent
    data object ConfirmAutoBackup : AccountBackupUiEvent

    /** Selects an option of the choice a sign-in asks for. Writes nothing. */
    data class SelectBackupSide(val side: BackupSide) : AccountBackupUiEvent

    /** Runs the selected option of the choice: a restore or a backup. */
    data object ConfirmBackupSide : AccountBackupUiEvent

    /** Runs again the step after a sign-in that failed, the one the dialog's operation names. Never the sign-in itself. */
    data object RetrySignInFollowUp : AccountBackupUiEvent
}
