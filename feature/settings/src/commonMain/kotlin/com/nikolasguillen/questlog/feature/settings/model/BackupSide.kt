package com.nikolasguillen.questlog.feature.settings.model

/**
 * Which side a sign-in keeps when the device and the account's backup both hold data. Each is a one-way copy: the
 * other side's data is replaced, never combined.
 */
internal enum class BackupSide {
    /**
     * The backup replaces the device's data. First, and the default selection, because it never destroys what is in
     * the cloud.
     */
    ALIGN_TO_CLOUD,

    /** The device's data replaces the backup. */
    OVERWRITE_CLOUD
}
