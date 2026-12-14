package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The last backup this device made, or the last one it restored, for one account.
 *
 * One row, fixed primary key `0` like `default_wishlist`, overwritten each time. It lives in the database it describes,
 * so a recreated database forgets it in the same moment. It is not user data: it is never backed up, never cleared by a
 * restore, and its writes do not count as a change to back up.
 *
 * @property accountId the account the backup belongs to.
 * @property fingerprint the fingerprint of the user data that was uploaded or restored.
 * @property createdAtEpochMillis the backup's manifest time.
 * @property listCount how many lists the backup holds, from the manifest.
 * @property gameCount how many saved games the backup holds, from the manifest.
 */
@Entity(tableName = BackupSyncRecordEntity.TABLE_NAME)
data class BackupSyncRecordEntity(
    @PrimaryKey val id: Int = 0,
    val accountId: String,
    val fingerprint: Long,
    val createdAtEpochMillis: Long,
    val listCount: Int,
    val gameCount: Int
) {
    companion object {
        const val TABLE_NAME = "backup_sync_record"
    }
}
