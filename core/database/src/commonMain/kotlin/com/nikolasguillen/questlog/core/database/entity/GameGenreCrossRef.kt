package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity

@Entity(
    tableName = GameGenreCrossRef.TABLE_NAME,
    primaryKeys = ["gameId", "genreId"]
)
data class GameGenreCrossRef(
    val gameId: Int,
    val genreId: Int
) {
    companion object {
        const val TABLE_NAME = "game_genre_cross_ref"
    }
}
