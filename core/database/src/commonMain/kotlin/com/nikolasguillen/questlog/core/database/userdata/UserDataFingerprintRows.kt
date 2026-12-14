package com.nikolasguillen.questlog.core.database.userdata

import com.nikolasguillen.questlog.core.database.entity.GameListCrossRef

/**
 * The part of [UserDataRows] that decides whether the user's data changed since the last backup: the same lists,
 * memberships, owned platforms and saved games, without the game details, which a refresh can rewrite and the user
 * cannot. Reading it is cheap enough to do on every change.
 *
 * @property lists every list.
 * @property defaultListId the list the default-wishlist pointer row points at.
 * @property memberships which game sits in which list.
 * @property ownedPlatformIds the platforms the user declared they own.
 * @property savedGames the games a backup carries: those in a list, or with a status or a priority.
 */
data class UserDataFingerprintRows(
    val lists: List<ListFingerprintRow>,
    val defaultListId: Long,
    val memberships: List<GameListCrossRef>,
    val ownedPlatformIds: List<Int>,
    val savedGames: List<SavedGameFingerprintRow>
)
