package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity

@Entity(
    tableName = GameCompanyCrossRef.TABLE_NAME,
    primaryKeys = ["gameId", "companyId"]
)
data class GameCompanyCrossRef(
    val gameId: Int,
    val companyId: Int,
    val isDeveloper: Boolean,
    val isPublisher: Boolean
) {
    companion object {
        const val TABLE_NAME = "game_company_cross_ref"
    }
}
