package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity

@Entity(
    tableName = GamePlatformCrossRef.TABLE_NAME,
    primaryKeys = ["gameId", "platformId"]
)
data class GamePlatformCrossRef(
    val gameId: Int,
    val platformId: Int,
    val releaseDate: Long? = null,
    val releaseDatePrecision: Int? = null
) {
    companion object {
        const val TABLE_NAME = "game_platform_cross_ref"
    }
}
