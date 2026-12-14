package com.nikolasguillen.questlog.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.nikolasguillen.questlog.core.database.QuestLogDatabase
import com.nikolasguillen.questlog.core.database.entity.BackupSyncRecordEntity
import com.nikolasguillen.questlog.core.database.entity.DefaultWishlistEntity
import com.nikolasguillen.questlog.core.database.entity.GameEngineCrossRef
import com.nikolasguillen.questlog.core.database.entity.GameEntity
import com.nikolasguillen.questlog.core.database.entity.GameGenreCrossRef
import com.nikolasguillen.questlog.core.database.entity.GameListCrossRef
import com.nikolasguillen.questlog.core.database.entity.ListEntity
import com.nikolasguillen.questlog.core.database.entity.OwnedPlatformEntity
import com.nikolasguillen.questlog.core.database.entity.PlatformEntity
import com.nikolasguillen.questlog.core.database.relation.GameWithAllDetails
import com.nikolasguillen.questlog.core.database.userdata.ListFingerprintRow
import com.nikolasguillen.questlog.core.database.userdata.SavedGameFingerprintRow
import com.nikolasguillen.questlog.core.database.userdata.UserDataFingerprintRows
import com.nikolasguillen.questlog.core.database.userdata.UserDataRows
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Reads and replaces all the user's data, each in one transaction, for the cloud backup, and tells the automatic backup
 * when that data may have changed.
 *
 * An abstract class and not an interface like the other DAOs: a transaction here has to call [GameDao.saveGame], and an
 * interface DAO cannot reach another DAO. Room gives an abstract DAO the database it is built from.
 */
@Dao
abstract class UserDataDao(private val database: QuestLogDatabase) {

    /** One consistent snapshot: a write between two of the reads would otherwise tear a game from its list. */
    @Transaction
    open suspend fun readUserData(): UserDataRows = UserDataRows(
        lists = readLists(),
        defaultListId = readDefaultListId(),
        memberships = readMemberships(),
        ownedPlatformIds = readOwnedPlatformIds(),
        ownedPlatforms = readOwnedPlatforms(),
        savedGames = readSavedGames()
    )

    /**
     * Emits after every write to a table a backup covers: the lists, the default pointer, the memberships, the owned
     * platforms and the games. A hint only, never proof of a change: a game detail refresh writes `games` too, and the
     * caller compares [readUserDataFingerprintRows] with the last backup to decide. It does not emit on collection, and
     * it never watches the backup's own bookkeeping tables, so recording a backup cannot trigger another one.
     */
    fun observeUserDataInvalidations(): Flow<Unit> =
        database.invalidationTracker
            .createFlow(
                ListEntity.TABLE_NAME,
                DefaultWishlistEntity.TABLE_NAME,
                GameListCrossRef.TABLE_NAME,
                OwnedPlatformEntity.TABLE_NAME,
                GameEntity.TABLE_NAME,
                emitInitialState = false
            )
            .map { }

    /**
     * The columns the automatic backup's fingerprint reads, in one consistent read, and nothing else: cheap enough to
     * run on every change. The saved games are the same set [readUserData] reads.
     */
    @Transaction
    open suspend fun readUserDataFingerprintRows(): UserDataFingerprintRows = UserDataFingerprintRows(
        lists = readListFingerprintRows(),
        defaultListId = readDefaultListId(),
        memberships = readMemberships(),
        ownedPlatformIds = readOwnedPlatformIds(),
        savedGames = readSavedGameFingerprintRows()
    )

    /**
     * Makes the user's data exactly [rows], all or nothing: the clears and the writes share one transaction, so a failure
     * anywhere leaves the database as it was.
     *
     * The `default_wishlist` row is deleted first and inserted after the lists, because its foreign key onto the lists
     * is `RESTRICT`. Every game is written through [GameDao.saveGame], the only write path for a game, which is why this
     * is an abstract class that can reach the other DAO. A game the device already has keeps its own `lastViewedAt`.
     *
     * A restore does **not** touch search history, `lastViewedAt`, the translations, the Discover caches or the release
     * reminders: those are not the user's data (FR-022). Games that are cached but not in [rows] stay, and lose their
     * status, priority and notes, because those belong to the data being replaced.
     *
     * [record] describes the restored data, and is written in the same transaction through
     * [BackupSyncDao.recordRestore]: no observer can see the new data next to the old record and take the restore for a
     * change to back up. The backup's own tables are not otherwise touched.
     */
    @Transaction
    open suspend fun replaceUserData(rows: UserDataRows, record: BackupSyncRecordEntity) {
        deleteDefaultList()
        deleteMemberships()
        deleteLists()
        deleteOwnedPlatforms()
        clearUserFieldsOnGames()

        insertLists(rows.lists)
        insertDefaultList(DefaultWishlistEntity(id = 0, listId = rows.defaultListId))

        val gameDao = database.gameDao()
        rows.savedGames.forEach { saved ->
            gameDao.saveGame(
                game = saved.game.copy(lastViewedAt = readLastViewedAt(saved.game.id)),
                platforms = saved.platformRefs.map { it.platform },
                platformCrossRefs = saved.platformRefs.map { it.crossRef },
                genres = saved.genres,
                genreCrossRefs = saved.genres.map { GameGenreCrossRef(gameId = saved.game.id, genreId = it.id) },
                companies = saved.companyRefs.map { it.company },
                companyCrossRefs = saved.companyRefs.map { it.crossRef },
                engines = saved.engines,
                engineCrossRefs = saved.engines.map { GameEngineCrossRef(gameId = saved.game.id, engineId = it.id) },
                artworks = saved.artworks,
                relatedGames = saved.relatedGames
            )
        }

        insertMemberships(rows.memberships)
        upsertPlatforms(rows.ownedPlatforms)
        insertOwnedPlatforms(rows.ownedPlatformIds.map { OwnedPlatformEntity(platformId = it) })

        database.backupSyncDao().recordRestore(record)
    }

    /**
     * Whether there is anything the user made. A fresh install's seeded default wishlist is not: backing up a device
     * that holds only that would replace a real backup with an empty one. So it is a saved game, **or more than one
     * list**, or an owned platform.
     */
    @Query(
        "SELECT EXISTS(" +
                "SELECT 1 FROM ${GameEntity.TABLE_NAME} LEFT JOIN ${GameListCrossRef.TABLE_NAME} " +
                "ON ${GameEntity.TABLE_NAME}.id = ${GameListCrossRef.TABLE_NAME}.gameId " +
                "WHERE ${GameListCrossRef.TABLE_NAME}.gameId IS NOT NULL " +
                "OR ${GameEntity.TABLE_NAME}.status IS NOT NULL OR ${GameEntity.TABLE_NAME}.priority IS NOT NULL" +
                ") OR (SELECT COUNT(*) FROM ${ListEntity.TABLE_NAME}) > 1 " +
                "OR EXISTS(SELECT 1 FROM ${OwnedPlatformEntity.TABLE_NAME})"
    )
    abstract suspend fun hasUserData(): Boolean

    @Query("SELECT * FROM ${ListEntity.TABLE_NAME}")
    protected abstract suspend fun readLists(): List<ListEntity>

    @Query("SELECT listId FROM ${DefaultWishlistEntity.TABLE_NAME} WHERE id = 0")
    protected abstract suspend fun readDefaultListId(): Long

    @Query("SELECT * FROM ${GameListCrossRef.TABLE_NAME}")
    protected abstract suspend fun readMemberships(): List<GameListCrossRef>

    @Query("SELECT platformId FROM ${OwnedPlatformEntity.TABLE_NAME}")
    protected abstract suspend fun readOwnedPlatformIds(): List<Int>

    @Query(
        "SELECT * FROM ${PlatformEntity.TABLE_NAME} WHERE id IN (SELECT platformId " +
                "FROM ${OwnedPlatformEntity.TABLE_NAME})"
    )
    protected abstract suspend fun readOwnedPlatforms(): List<PlatformEntity>

    /** The same predicate as [GameDao.getSavedGames]: in some list, or with a status, or with a priority. */
    @Transaction
    @Query(
        "SELECT DISTINCT ${GameEntity.TABLE_NAME}.* FROM ${GameEntity.TABLE_NAME} " +
                "LEFT JOIN ${GameListCrossRef.TABLE_NAME} " +
                "ON ${GameEntity.TABLE_NAME}.id = ${GameListCrossRef.TABLE_NAME}.gameId " +
                "WHERE ${GameListCrossRef.TABLE_NAME}.gameId IS NOT NULL " +
                "OR ${GameEntity.TABLE_NAME}.status IS NOT NULL OR ${GameEntity.TABLE_NAME}.priority IS NOT NULL"
    )
    protected abstract suspend fun readSavedGames(): List<GameWithAllDetails>

    @Query("SELECT id, name, description, icon, coverImagePath FROM ${ListEntity.TABLE_NAME}")
    protected abstract suspend fun readListFingerprintRows(): List<ListFingerprintRow>

    /** The same predicate as [readSavedGames], reading only the user's own columns. */
    @Query(
        "SELECT DISTINCT ${GameEntity.TABLE_NAME}.id, ${GameEntity.TABLE_NAME}.status, " +
                "${GameEntity.TABLE_NAME}.priority, ${GameEntity.TABLE_NAME}.notes " +
                "FROM ${GameEntity.TABLE_NAME} " +
                "LEFT JOIN ${GameListCrossRef.TABLE_NAME} " +
                "ON ${GameEntity.TABLE_NAME}.id = ${GameListCrossRef.TABLE_NAME}.gameId " +
                "WHERE ${GameListCrossRef.TABLE_NAME}.gameId IS NOT NULL " +
                "OR ${GameEntity.TABLE_NAME}.status IS NOT NULL OR ${GameEntity.TABLE_NAME}.priority IS NOT NULL"
    )
    protected abstract suspend fun readSavedGameFingerprintRows(): List<SavedGameFingerprintRow>

    /** The cover files the lists point at, so a restore can sweep the ones nothing references and, later, the replaced ones. */
    @Query("SELECT coverImagePath FROM ${ListEntity.TABLE_NAME} WHERE coverImagePath IS NOT NULL")
    abstract suspend fun readCoverPaths(): List<String>

    @Query("DELETE FROM ${DefaultWishlistEntity.TABLE_NAME}")
    protected abstract suspend fun deleteDefaultList()

    @Query("DELETE FROM ${GameListCrossRef.TABLE_NAME}")
    protected abstract suspend fun deleteMemberships()

    @Query("DELETE FROM ${ListEntity.TABLE_NAME}")
    protected abstract suspend fun deleteLists()

    @Query("DELETE FROM ${OwnedPlatformEntity.TABLE_NAME}")
    protected abstract suspend fun deleteOwnedPlatforms()

    @Query("UPDATE ${GameEntity.TABLE_NAME} SET status = NULL, priority = NULL, notes = ''")
    protected abstract suspend fun clearUserFieldsOnGames()

    @Query("SELECT lastViewedAt FROM ${GameEntity.TABLE_NAME} WHERE id = :gameId")
    protected abstract suspend fun readLastViewedAt(gameId: Int): Long?

    // The lists keep the ids they had, so the memberships and the default pointer still line up.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertLists(lists: List<ListEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertDefaultList(defaultList: DefaultWishlistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertMemberships(memberships: List<GameListCrossRef>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun upsertPlatforms(platforms: List<PlatformEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertOwnedPlatforms(owned: List<OwnedPlatformEntity>)
}
