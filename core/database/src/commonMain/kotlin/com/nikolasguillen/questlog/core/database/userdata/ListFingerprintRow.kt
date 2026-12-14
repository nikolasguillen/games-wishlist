package com.nikolasguillen.questlog.core.database.userdata

import com.nikolasguillen.questlog.core.model.WishlistIcon

/** The columns of one list that a backup carries, and nothing else: what the automatic backup's fingerprint reads. */
data class ListFingerprintRow(
    val id: Long,
    val name: String,
    val description: String,
    val icon: WishlistIcon?,
    val coverImagePath: String?
)
