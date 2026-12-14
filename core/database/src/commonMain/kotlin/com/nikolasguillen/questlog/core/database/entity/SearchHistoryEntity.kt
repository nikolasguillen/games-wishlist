package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = SearchHistoryEntity.TABLE_NAME)
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestamp: Long
) {
    companion object {
        const val TABLE_NAME = "search_history"
    }
}
