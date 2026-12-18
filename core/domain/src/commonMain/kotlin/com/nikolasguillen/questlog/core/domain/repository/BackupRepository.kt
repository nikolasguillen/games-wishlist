package com.nikolasguillen.questlog.core.domain.repository

import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.AutoBackupOutcome
import com.nikolasguillen.questlog.core.model.BackupComparison
import com.nikolasguillen.questlog.core.model.BackupInfo
import kotlinx.coroutines.flow.Flow

/**
 * The user's data in the cloud: lists, saved games and owned platforms. The owner-approved third repository, kept apart
 * from [GameRepository] because it moves whole snapshots rather than individual games. Every member that touches the
 * network returns `NotSignedIn` for a signed-out caller.
 */
interface BackupRepository {
    /** `Success(null)` means signed in with no backup yet. */
    suspend fun getBackupInfo(): AppResult<BackupInfo?>

    /** Replaces the backup with the device's current data and returns what it now holds. */
    suspend fun backUp(): AppResult<BackupInfo>

    /**
     * Replaces the device's lists, saved games, list membership, default wishlist and owned platforms with the backup,
     * all or nothing: a failure at any point leaves the device exactly as it was. Search history, recently viewed games
     * and settings are not touched. Fails with `BackupNotFound` when there is no backup.
     */
    suspend fun restore(): AppResult<BackupInfo>

    /**
     * Whether the device holds anything beyond a fresh install's seeded default wishlist. DB-only, hence no
     * [AppResult].
     */
    suspend fun hasLocalUserData(): Boolean

    /**
     * What the signed-in account's backup and this device each hold, and whether they have been brought together, read
     * in one go under the same lock as backing up and restoring. Reads only: nothing is written on either side.
     */
    suspend fun compareWithCloud(): AppResult<BackupComparison>

    /**
     * Deletes the cloud backup: every part first, then the manifest, so the account never keeps a manifest that points
     * at parts that are gone. Succeeds when there is nothing to delete. The device's data is untouched.
     */
    suspend fun deleteBackup(): AppResult<Unit>

    /**
     * Backs up only when it is both needed and safe, under the same lock as the manual operations, so it never runs
     * between their checks and their writes. In order: signed in; the account is not being deleted; the device's data
     * differs from the last backup or restore for this account; the device is not empty; and the device is paired with
     * the account, or the account has no backup yet. A refusal by design is a [AutoBackupOutcome], not a failure.
     */
    suspend fun backUpAutomatically(): AppResult<AutoBackupOutcome>

    /**
     * Whether the device's data differs from the last backup or restore this device made for the signed-in account.
     * Local and cheap: no network. `true` when there is no such backup; `false` when signed out, since nothing can be
     * backed up.
     */
    suspend fun hasPendingChanges(): Boolean

    /**
     * The last backup this device made or restored for the signed-in account, and every later change; `null` when there
     * is none, or when it belongs to another account. Read from the device, never from the network.
     */
    fun observeLastBackup(): Flow<BackupInfo?>

    /**
     * Emits whenever a table a backup covers is written. A hint only, since writes that change nothing a backup carries
     * emit too: check [hasPendingChanges] before acting on it.
     */
    fun observeUserDataInvalidations(): Flow<Unit>
}
