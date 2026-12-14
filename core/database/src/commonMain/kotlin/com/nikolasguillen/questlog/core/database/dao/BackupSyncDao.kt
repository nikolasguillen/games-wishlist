package com.nikolasguillen.questlog.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.nikolasguillen.questlog.core.database.entity.BackupSyncRecordEntity
import com.nikolasguillen.questlog.core.database.entity.PairedAccountEntity
import kotlinx.coroutines.flow.Flow

/**
 * The device's memory of its backups: the last backup it made or restored, and the accounts it has been paired with.
 * The three `@Transaction` bodies are the only writers the repository uses; the single-statement members exist for
 * them.
 */
@Dao
interface BackupSyncDao {
    @Query("SELECT * FROM ${BackupSyncRecordEntity.TABLE_NAME} WHERE id = 0")
    fun observeRecord(): Flow<BackupSyncRecordEntity?>

    @Query("SELECT * FROM ${BackupSyncRecordEntity.TABLE_NAME} WHERE id = 0")
    suspend fun getRecord(): BackupSyncRecordEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM ${PairedAccountEntity.TABLE_NAME} WHERE accountId = :accountId)")
    suspend fun isPaired(accountId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecord(record: BackupSyncRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPairedAccount(account: PairedAccountEntity)

    @Query("DELETE FROM ${PairedAccountEntity.TABLE_NAME} WHERE accountId != :accountId")
    suspend fun deletePairedAccountsExcept(accountId: String)

    @Query("DELETE FROM ${PairedAccountEntity.TABLE_NAME} WHERE accountId = :accountId")
    suspend fun deletePairedAccount(accountId: String)

    @Query("DELETE FROM ${BackupSyncRecordEntity.TABLE_NAME} WHERE accountId = :accountId")
    suspend fun deleteRecordOf(accountId: String)

    /** A backup to [BackupSyncRecordEntity.accountId] succeeded: remember it, and pair the account. */
    @Transaction
    suspend fun recordBackup(record: BackupSyncRecordEntity) {
        upsertRecord(record)
        upsertPairedAccount(PairedAccountEntity(record.accountId))
    }

    /**
     * A restore from [BackupSyncRecordEntity.accountId] succeeded: remember it, and make that account the only paired
     * one. The device now holds that account's data, so an automatic backup to any other account would overwrite that
     * account's backup with data that is not its own.
     */
    @Transaction
    suspend fun recordRestore(record: BackupSyncRecordEntity) {
        upsertRecord(record)
        deletePairedAccountsExcept(record.accountId)
        upsertPairedAccount(PairedAccountEntity(record.accountId))
    }

    /** The account's backup is being deleted: unpair it, and forget its record if the record is that account's. */
    @Transaction
    suspend fun forgetAccount(accountId: String) {
        deletePairedAccount(accountId)
        deleteRecordOf(accountId)
    }
}
