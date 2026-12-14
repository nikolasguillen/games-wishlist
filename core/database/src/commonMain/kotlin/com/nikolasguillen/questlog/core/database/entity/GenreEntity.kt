package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = GenreEntity.TABLE_NAME)
data class GenreEntity(
    @PrimaryKey val id: Int,
    val name: String
) {
    companion object {
        const val TABLE_NAME = "genres"
    }
}
