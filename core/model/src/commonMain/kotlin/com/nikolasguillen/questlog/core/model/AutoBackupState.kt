package com.nikolasguillen.questlog.core.model

/**
 * Everything the account screen needs to show about the automatic backup.
 *
 * @property available whether automatic backup exists in this build. When `false`, neither the switch nor the
 * status is shown, whatever the stored switch value is.
 * @property enabled the user's switch.
 * @property consentAccepted whether the one-time confirmation was ever accepted on this device.
 * @property status where the automatic backup stands.
 * @property lastBackup the last backup this device made or restored for the signed-in account; `null` when there is
 * none, or when it belongs to another account.
 */
data class AutoBackupState(
    val available: Boolean,
    val enabled: Boolean,
    val consentAccepted: Boolean,
    val status: AutoBackupStatus,
    val lastBackup: BackupInfo?
)
