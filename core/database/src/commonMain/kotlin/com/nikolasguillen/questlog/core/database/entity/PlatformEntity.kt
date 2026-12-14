package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = PlatformEntity.TABLE_NAME)
data class PlatformEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val abbreviation: String?,
    val generation: Int?,
    val category: Int?,
    val platformFamily: Int?
) {
    companion object {
        const val TABLE_NAME = "platforms"
    }
}
