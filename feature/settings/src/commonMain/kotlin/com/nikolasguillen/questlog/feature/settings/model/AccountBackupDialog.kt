package com.nikolasguillen.questlog.feature.settings.model

import androidx.compose.runtime.Immutable
import com.nikolasguillen.questlog.core.ui.model.UiText

/**
 * What the screen shows over itself: a confirmation before a cloud action runs, the progress of a sign-in, sign-out or
 * account deletion, or the choice a sign-in asks for when both sides hold data.
 */
@Immutable
internal sealed interface AccountBackupDialog {
    /** Restoring replaces the lists, saved games and owned platforms the device already has, and cannot be undone. */
    data object ConfirmRestore : AccountBackupDialog

    /** Backing up a device with nothing on it would replace a real backup with an empty one. */
    data object ConfirmEmptyBackup : AccountBackupDialog

    /** Signing out only ends the session: the device's data and the cloud backup stay. It is asked because it is one tap away. */
    data object ConfirmSignOut : AccountBackupDialog

    /** Deleting removes the account and its cloud backup for good. The data on the device stays. */
    data object ConfirmDeleteAccount : AccountBackupDialog

    /**
     * Automatic backup writes to the account without asking each time, so turning it on is confirmed once per device.
     */
    data object ConfirmAutoBackup : AccountBackupDialog

    /**
     * The device and the account's backup both hold data and the device was never paired with the account, so the
     * sign-in asks which side to keep. Nothing is written on either side until it is confirmed; dismissing it, by its
     * button, back or a tap outside, is "decide later".
     *
     * @property choice what each option deletes.
     * @property selected the option the confirm button runs.
     */
    data class ChooseBackupSide(
        val choice: BackupChoiceUiModel,
        val selected: BackupSide = BackupSide.ALIGN_TO_CLOUD
    ) : AccountBackupDialog

    /**
     * A sign-in, sign-out or account deletion, from start to finish. While [outcome] is `null` it is running: the dialog shows a loader and
     * cannot be dismissed. Once the operation ends [outcome] says how it went and the dialog is closed with a button.
     * [operation] can also be `RESTORE` or `BACK_UP`, for the copy that follows a sign-in.
     *
     * [canRetry] only means something once [outcome] is set: it marks a failed step after a sign-in (the check, the
     * restore or the backup), which Retry runs again. The user stays signed in either way.
     */
    data class AccountChange(
        val operation: CloudOperation,
        val outcome: UiText? = null,
        val canRetry: Boolean = false
    ) : AccountBackupDialog {
        val running: Boolean get() = outcome == null
    }
}
