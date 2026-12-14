package com.nikolasguillen.questlog.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.nikolasguillen.questlog.core.database.entity.CompanyEntity
import com.nikolasguillen.questlog.core.database.entity.DefaultWishlistEntity
import com.nikolasguillen.questlog.core.database.entity.EngineEntity
import com.nikolasguillen.questlog.core.database.entity.GameArtworkEntity
import com.nikolasguillen.questlog.core.database.entity.GameCompanyCrossRef
import com.nikolasguillen.questlog.core.database.entity.GameEngineCrossRef
import com.nikolasguillen.questlog.core.database.entity.GameEntity
import com.nikolasguillen.questlog.core.database.entity.GameGenreCrossRef
import com.nikolasguillen.questlog.core.database.entity.GameListCrossRef
import com.nikolasguillen.questlog.core.database.entity.GamePlatformCrossRef
import com.nikolasguillen.questlog.core.database.entity.GenreEntity
import com.nikolasguillen.questlog.core.database.entity.PlatformEntity
import com.nikolasguillen.questlog.core.database.entity.RelatedGameEntity
import com.nikolasguillen.questlog.core.database.relation.GameWithAllDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Transaction
    @Query(
        "SELECT * FROM ${GameEntity.TABLE_NAME} " +
                "INNER JOIN ${GameListCrossRef.TABLE_NAME} " +
                "ON ${GameEntity.TABLE_NAME}.id = ${GameListCrossRef.TABLE_NAME}.gameId " +
                "WHERE ${GameListCrossRef.TABLE_NAME}.listId = (SELECT listId FROM ${DefaultWishlistEntity.TABLE_NAME})"
    )
    fun getWishlistedGames(): Flow<List<GameWithAllDetails>>

    /**
     * Every game the user actually acted on, across all their lists.
     *
     * The `games` table doubles as a cache of everything ever opened, so plain membership is not
     * enough: a game qualifies if it sits in some list, or if the user gave it a status or a
     * priority. That second clause is what keeps a title the user dropped *and* removed from the
     * wishlist in the set — its `DROPPED` status is a signal precisely because they rejected it.
     */
    @Transaction
    @Query(
        "SELECT DISTINCT ${GameEntity.TABLE_NAME}.* FROM ${GameEntity.TABLE_NAME} " +
                "LEFT JOIN ${GameListCrossRef.TABLE_NAME} " +
                "ON ${GameEntity.TABLE_NAME}.id = ${GameListCrossRef.TABLE_NAME}.gameId " +
                "WHERE ${GameListCrossRef.TABLE_NAME}.gameId IS NOT NULL " +
                "OR ${GameEntity.TABLE_NAME}.status IS NOT NULL OR ${GameEntity.TABLE_NAME}.priority IS NOT NULL"
    )
    fun getSavedGames(): Flow<List<GameWithAllDetails>>

    /** One-shot mirror of [getSavedGames]'s WHERE clause, for the Radar refresh worker, which runs off a `Flow` collector. */
    @Query(
        "SELECT DISTINCT ${GameEntity.TABLE_NAME}.id FROM ${GameEntity.TABLE_NAME} " +
                "LEFT JOIN ${GameListCrossRef.TABLE_NAME} " +
                "ON ${GameEntity.TABLE_NAME}.id = ${GameListCrossRef.TABLE_NAME}.gameId " +
                "WHERE ${GameListCrossRef.TABLE_NAME}.gameId IS NOT NULL " +
                "OR ${GameEntity.TABLE_NAME}.status IS NOT NULL OR ${GameEntity.TABLE_NAME}.priority IS NOT NULL"
    )
    suspend fun getSavedGameIds(): List<Int>

    @Transaction
    @Query("SELECT * FROM ${GameEntity.TABLE_NAME} WHERE id = :id")
    suspend fun getGameById(id: Int): GameWithAllDetails?

    @Transaction
    @Query("SELECT * FROM ${GameEntity.TABLE_NAME} WHERE id = :id")
    fun observeGameById(id: Int): Flow<GameWithAllDetails?>

    @Transaction
    @Query("SELECT * FROM ${GameEntity.TABLE_NAME} WHERE lastViewedAt IS NOT NULL ORDER BY lastViewedAt DESC LIMIT 10")
    fun getRecentlyViewedGames(): Flow<List<GameWithAllDetails>>

    @Query("UPDATE ${GameEntity.TABLE_NAME} SET lastViewedAt = NULL WHERE id = :gameId")
    suspend fun clearLastViewedAt(gameId: Int)

    @Query("UPDATE ${GameEntity.TABLE_NAME} SET lastViewedAt = NULL")
    suspend fun clearAllLastViewedAt()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGame(game: GameEntity)

    @Update
    suspend fun updateGame(game: GameEntity)

    @Delete
    suspend fun deleteGame(game: GameEntity)

    @Transaction
    @Query(
        "SELECT * FROM ${GameEntity.TABLE_NAME} INNER JOIN ${GameListCrossRef.TABLE_NAME} " +
                "ON ${GameEntity.TABLE_NAME}.id = ${GameListCrossRef.TABLE_NAME}.gameId " +
                "WHERE ${GameListCrossRef.TABLE_NAME}.listId = :listId"
    )
    fun getGamesByListId(listId: Long): Flow<List<GameWithAllDetails>>

    @Query("SELECT EXISTS(SELECT 1 FROM ${GameListCrossRef.TABLE_NAME} WHERE gameId = :gameId AND listId = :listId)")
    suspend fun isGameInList(gameId: Int, listId: Long): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM ${GameEntity.TABLE_NAME} WHERE id = :id)")
    suspend fun gameExists(id: Int): Boolean

    /**
     * The subquery, rather than a concrete id, is what makes this re-emit when the default moves: Room's
     * invalidation tracker watches `default_wishlist` as well as the cross-ref table.
     */
    @Query(
        "SELECT gameId FROM ${GameListCrossRef.TABLE_NAME} WHERE listId = (SELECT listId " +
                "FROM ${DefaultWishlistEntity.TABLE_NAME})"
    )
    fun observeGameIdsInDefaultList(): Flow<List<Int>>

    @Query("SELECT listId FROM ${GameListCrossRef.TABLE_NAME} WHERE gameId = :gameId")
    fun getListIdsForGame(gameId: Int): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGameListCrossRef(crossRef: GameListCrossRef)

    @Delete
    suspend fun deleteGameListCrossRef(crossRef: GameListCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlatform(platform: PlatformEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGamePlatformCrossRef(crossRef: GamePlatformCrossRef)

    @Query("DELETE FROM ${GamePlatformCrossRef.TABLE_NAME} WHERE gameId = :gameId")
    suspend fun deletePlatformRefsByGameId(gameId: Int)

    /**
     * Targeted per-row upsert for the Radar release-date refresh, deliberately **not** routed through
     * [saveGame]: that deletes and reinserts *all* platform refs for a game, which would drop platforms
     * this chunked refresh didn't happen to touch in this pass.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGamePlatformCrossRefs(crossRefs: List<GamePlatformCrossRef>)

    /**
     * Backfills a [PlatformEntity] the Radar refresh learned a release date for but whose detail screen
     * was never opened, so it doesn't silently drop out of the [GamePlatformWithDetails] `@Relation` join.
     * `IGNORE`, not `REPLACE`: this refresh's query is lean (id + name only) and must never overwrite a
     * richer [PlatformEntity] a prior detail fetch already populated.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlatformIfAbsent(platform: PlatformEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGenre(genre: GenreEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGameGenreCrossRef(crossRef: GameGenreCrossRef)

    @Query("DELETE FROM ${GameGenreCrossRef.TABLE_NAME} WHERE gameId = :gameId")
    suspend fun deleteGenreRefsByGameId(gameId: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCompany(company: CompanyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGameCompanyCrossRef(crossRef: GameCompanyCrossRef)

    @Query("DELETE FROM ${GameCompanyCrossRef.TABLE_NAME} WHERE gameId = :gameId")
    suspend fun deleteCompanyRefsByGameId(gameId: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEngine(engine: EngineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGameEngineCrossRef(crossRef: GameEngineCrossRef)

    @Query("DELETE FROM ${GameEngineCrossRef.TABLE_NAME} WHERE gameId = :gameId")
    suspend fun deleteEngineRefsByGameId(gameId: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGameArtwork(artwork: GameArtworkEntity)

    @Query("DELETE FROM ${GameArtworkEntity.TABLE_NAME} WHERE gameId = :gameId")
    suspend fun deleteArtworksByGameId(gameId: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRelatedGame(relatedGame: RelatedGameEntity)

    @Query("DELETE FROM ${RelatedGameEntity.TABLE_NAME} WHERE parentId = :parentId")
    suspend fun deleteRelatedGamesByParentId(parentId: Int)

    @Transaction
    suspend fun saveGame(
        game: GameEntity,
        platforms: List<PlatformEntity>,
        platformCrossRefs: List<GamePlatformCrossRef>,
        genres: List<GenreEntity>,
        genreCrossRefs: List<GameGenreCrossRef>,
        companies: List<CompanyEntity>,
        companyCrossRefs: List<GameCompanyCrossRef>,
        engines: List<EngineEntity> = emptyList(),
        engineCrossRefs: List<GameEngineCrossRef> = emptyList(),
        artworks: List<GameArtworkEntity> = emptyList(),
        relatedGames: List<RelatedGameEntity> = emptyList()
    ) {
        insertGame(game)

        // The cross-refs and the child rows are cleared first because they are keyed by the game, not by a
        // stable id of their own: a game that lost a genre, a platform, a publisher or an engine upstream,
        // or whose gallery shrank, would otherwise keep the leftovers forever — a REPLACE insert only
        // overwrites the rows that came back. The lookup tables are shared between games and stay.
        deletePlatformRefsByGameId(game.id)
        platforms.forEach { insertPlatform(it) }
        platformCrossRefs.forEach { insertGamePlatformCrossRef(it) }

        deleteGenreRefsByGameId(game.id)
        genres.forEach { insertGenre(it) }
        genreCrossRefs.forEach { insertGameGenreCrossRef(it) }

        deleteCompanyRefsByGameId(game.id)
        companies.forEach { insertCompany(it) }
        companyCrossRefs.forEach { insertGameCompanyCrossRef(it) }

        deleteEngineRefsByGameId(game.id)
        engines.forEach { insertEngine(it) }
        engineCrossRefs.forEach { insertGameEngineCrossRef(it) }

        deleteArtworksByGameId(game.id)
        artworks.forEach { insertGameArtwork(it) }

        deleteRelatedGamesByParentId(game.id)
        relatedGames.forEach { insertRelatedGame(it) }
    }
}
