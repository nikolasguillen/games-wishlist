package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity

@Entity(
    tableName = CachedGameGenreCrossRef.TABLE_NAME,
    primaryKeys = ["gameId", "genreId"]
)
data class CachedGameGenreCrossRef(
    val gameId: Int,
    val genreId: Int
) {
    companion object {
        const val TABLE_NAME = "cached_game_genre_cross_ref"
    }
}
