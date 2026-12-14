package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * An account this device has been brought together with, by a restore or a backup. An automatic backup only ever
 * replaces the backup of a paired account (or of an account that has none).
 *
 * One row per account rather than a list-shaped column. Signing out leaves the row in place; a restore from another
 * account removes it, because the device then holds that other account's data.
 */
@Entity(tableName = PairedAccountEntity.TABLE_NAME)
data class PairedAccountEntity(
    @PrimaryKey val accountId: String
) {
    companion object {
        const val TABLE_NAME = "backup_paired_accounts"
    }
}
