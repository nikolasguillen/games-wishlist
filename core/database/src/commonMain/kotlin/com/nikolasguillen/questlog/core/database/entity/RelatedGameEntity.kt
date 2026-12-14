package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity

@Entity(
    tableName = RelatedGameEntity.TABLE_NAME,
    primaryKeys = ["parentId", "relatedGameId", "relationType"]
)
data class RelatedGameEntity(
    val parentId: Int,
    val relatedGameId: Int,
    val name: String,
    val coverUrl: String?,
    val relationType: String
) {
    companion object {
        const val TABLE_NAME = "related_games"
    }
}
