package com.nikolasguillen.questlog.core.model

/**
 * The facts a sign-in decides on, read together under the backup lock right after it, so none of them can come from
 * before a backup or a restore and the others from after it.
 *
 * @property cloud what the account's backup holds; `null` when it has none.
 * @property pairedWithAccount whether this device already made or restored a backup for the signed-in account.
 * @property local what the device holds.
 */
data class BackupComparison(
    val cloud: BackupInfo?,
    val pairedWithAccount: Boolean,
    val local: LocalDataSummary
)
