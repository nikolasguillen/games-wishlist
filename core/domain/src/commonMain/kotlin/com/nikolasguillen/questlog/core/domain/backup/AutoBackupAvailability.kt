package com.nikolasguillen.questlog.core.domain.backup

import kotlinx.coroutines.flow.Flow

/**
 * The single place that decides whether automatic backup exists in this build. Today it is a build-time flag; the
 * Pro unlock system will rebind this contract and change nothing else, which is why it is a [Flow] (an unlock can
 * arrive mid-session).
 */
interface AutoBackupAvailability {
    /** Emits whether automatic backup is available, and every later change. */
    fun observeAvailable(): Flow<Boolean>
}
