package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity

@Entity(
    tableName = GameEngineCrossRef.TABLE_NAME,
    primaryKeys = ["gameId", "engineId"]
)
data class GameEngineCrossRef(
    val gameId: Int,
    val engineId: Int
) {
    companion object {
        const val TABLE_NAME = "game_engine_cross_ref"
    }
}
