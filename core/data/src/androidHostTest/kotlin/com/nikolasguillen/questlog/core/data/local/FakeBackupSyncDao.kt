package com.nikolasguillen.questlog.core.data.local

import com.nikolasguillen.questlog.core.database.dao.BackupSyncDao
import com.nikolasguillen.questlog.core.database.entity.BackupSyncRecordEntity
import com.nikolasguillen.questlog.core.database.entity.PairedAccountEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * An in-memory [BackupSyncDao]. It implements only the single statements and inherits `recordBackup`, `recordRestore`
 * and `forgetAccount` from the interface, so the tests exercise the real pairing rules rather than a copy of them.
 * [recordedBackups] logs every `recordBackup` call, and [pairingQueries] every account `isPaired` was asked about.
 */
class FakeBackupSyncDao(
    initialRecord: BackupSyncRecordEntity? = null,
    initialPaired: Set<String> = emptySet()
) : BackupSyncDao {
    val record = MutableStateFlow(initialRecord)
    val paired = initialPaired.toMutableSet()
    val recordedBackups = mutableListOf<BackupSyncRecordEntity>()
    val pairingQueries = mutableListOf<String>()

    override fun observeRecord(): Flow<BackupSyncRecordEntity?> = record

    override suspend fun getRecord(): BackupSyncRecordEntity? = record.value

    override suspend fun isPaired(accountId: String): Boolean {
        pairingQueries += accountId
        return accountId in paired
    }

    override suspend fun upsertRecord(record: BackupSyncRecordEntity) {
        this.record.value = record
    }

    override suspend fun upsertPairedAccount(account: PairedAccountEntity) {
        paired += account.accountId
    }

    override suspend fun deletePairedAccountsExcept(accountId: String) {
        paired.retainAll { it == accountId }
    }

    override suspend fun deletePairedAccount(accountId: String) {
        paired -= accountId
    }

    override suspend fun deleteRecordOf(accountId: String) {
        if (record.value?.accountId == accountId) record.value = null
    }

    override suspend fun recordBackup(record: BackupSyncRecordEntity) {
        recordedBackups += record
        super.recordBackup(record)
    }
}
