package com.nikolasguillen.questlog.core.domain.settings

import kotlinx.coroutines.flow.Flow

/**
 * Reads and writes the automatic-backup switch and its one-time consent. Both are device-wide, not per account.
 * Contract only: `:core:domain` never imports `androidx.datastore`.
 */
interface AutoBackupPreferenceStore {
    /** Emits whether the user turned automatic backup on, and every subsequent change. `false` until first set. */
    fun observeAutoBackupEnabled(): Flow<Boolean>

    /** Emits whether the one-time confirmation was ever accepted on this device. Never goes back to `false`. */
    fun observeConsentAccepted(): Flow<Boolean>

    /** Turns automatic backup on or off. Turning it on also records the one-time consent, in the same write. */
    suspend fun setAutoBackupEnabled(enabled: Boolean)
}
