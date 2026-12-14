package com.nikolasguillen.questlog.core.model

/**
 * Why the automatic backup refused to write, by design rather than by failure.
 *
 * [ACCOUNT_HAS_OTHER_BACKUP]: the account already has a backup and this device was never brought together with it
 * (by a restore or a manual backup), so writing would replace data the device has never seen.
 * [NOTHING_TO_BACK_UP]: the device holds nothing a backup covers, so writing would replace a backup with an empty one.
 */
enum class AutoBackupPauseReason { ACCOUNT_HAS_OTHER_BACKUP, NOTHING_TO_BACK_UP }
