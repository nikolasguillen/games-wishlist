package com.nikolasguillen.questlog.core.database.userdata

import com.nikolasguillen.questlog.core.model.GameStatus

/**
 * The user's own columns of one saved game, and nothing a refresh could rewrite: what the automatic backup's
 * fingerprint reads.
 */
data class SavedGameFingerprintRow(
    val id: Int,
    val status: GameStatus?,
    val priority: Int?,
    val notes: String
)
