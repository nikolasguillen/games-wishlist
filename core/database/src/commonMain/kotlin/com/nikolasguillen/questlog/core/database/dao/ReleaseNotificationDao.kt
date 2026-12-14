package com.nikolasguillen.questlog.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nikolasguillen.questlog.core.database.entity.ReleaseNotificationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReleaseNotificationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReleaseNotificationEntity)

    @Query("DELETE FROM ${ReleaseNotificationEntity.TABLE_NAME} WHERE gameId = :gameId")
    suspend fun delete(gameId: Int)

    @Query("SELECT gameId FROM ${ReleaseNotificationEntity.TABLE_NAME}")
    fun observeGameIds(): Flow<List<Int>>

    @Query("SELECT * FROM ${ReleaseNotificationEntity.TABLE_NAME} WHERE gameId = :gameId")
    suspend fun get(gameId: Int): ReleaseNotificationEntity?

    @Query("UPDATE ${ReleaseNotificationEntity.TABLE_NAME} SET notifiedForDate = :date WHERE gameId = :gameId")
    suspend fun markNotified(gameId: Int, date: Long)
}
