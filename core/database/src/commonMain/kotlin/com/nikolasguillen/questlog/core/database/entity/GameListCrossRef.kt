package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity

@Entity(
    tableName = GameListCrossRef.TABLE_NAME,
    primaryKeys = ["gameId", "listId"]
)
data class GameListCrossRef(
    val gameId: Int,
    val listId: Long
) {
    companion object {
        const val TABLE_NAME = "game_list_cross_ref"
    }
}
