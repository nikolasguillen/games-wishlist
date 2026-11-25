package com.nikolasguillen.questlog.core.data.repository

import com.nikolasguillen.questlog.core.data.local.WishlistCoverImageStorage
import com.nikolasguillen.questlog.core.database.dao.DiscoverCacheDao
import com.nikolasguillen.questlog.core.database.dao.GameDao
import com.nikolasguillen.questlog.core.database.dao.ListDao
import com.nikolasguillen.questlog.core.database.dao.PlatformDao
import com.nikolasguillen.questlog.core.database.dao.ReleaseNotificationDao
import com.nikolasguillen.questlog.core.database.dao.SearchHistoryDao
import com.nikolasguillen.questlog.core.database.entity.GameEntity
import com.nikolasguillen.questlog.core.database.relation.GameWithAllDetails
import com.nikolasguillen.questlog.core.model.GameType
import com.nikolasguillen.questlog.core.network.IgdbApiService
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the list-membership flags [GameRepositoryImpl.observeGameDetail] derives: `isWishlisted` follows the
 * default list only, while `isInAnyList` follows every list, so a game saved only in a custom list is still
 * reported as saved.
 */
class GameRepositoryImplObserveGameDetailTest {

    private val gameDao = mockk<GameDao>(relaxed = true)
    private val listDao = mockk<ListDao>(relaxed = true)

    private val repository = GameRepositoryImpl(
        apiService = mockk<IgdbApiService>(relaxed = true),
        gameDao = gameDao,
        listDao = listDao,
        platformDao = mockk<PlatformDao>(relaxed = true),
        searchHistoryDao = mockk<SearchHistoryDao>(relaxed = true),
        discoverCacheDao = mockk<DiscoverCacheDao>(relaxed = true),
        releaseNotificationDao = mockk<ReleaseNotificationDao>(relaxed = true),
        coverImageStorage = mockk<WishlistCoverImageStorage>(relaxed = true)
    )

    private fun stub(defaultListId: Long, listIds: List<Long>) {
        every { gameDao.observeGameById(1) } returns flowOf(
            GameWithAllDetails(
                game = GameEntity(
                    id = 1, name = "Cindergate", description = "", released = null, backgroundImage = null,
                    rating = 0.0, metacritic = null, gameTypeId = GameType.MAIN_GAME.id, notes = "",
                    priority = null, status = null, url = null
                ),
                platformRefs = emptyList(), genres = emptyList(), companyRefs = emptyList(),
                relatedGames = emptyList(), engines = emptyList(), artworks = emptyList()
            )
        )
        every { listDao.observeDefaultListId() } returns flowOf(defaultListId)
        every { gameDao.getListIdsForGame(1) } returns flowOf(listIds)
    }

    @Test
    fun `a game only in a non-default list is in a list but not wishlisted`() = runTest {
        stub(defaultListId = 7L, listIds = listOf(5L))

        val game = repository.observeGameDetail(1).first()!!

        assertTrue(game.isInAnyList)
        assertFalse(game.isWishlisted)
    }

    @Test
    fun `a game in the default list is both wishlisted and in a list`() = runTest {
        stub(defaultListId = 7L, listIds = listOf(7L))

        val game = repository.observeGameDetail(1).first()!!

        assertTrue(game.isInAnyList)
        assertTrue(game.isWishlisted)
    }

    @Test
    fun `changing the default list moves the wishlisted flag`() = runTest {
        stub(defaultListId = 5L, listIds = listOf(5L))
        assertTrue(repository.observeGameDetail(1).first()!!.isWishlisted)

        stub(defaultListId = 7L, listIds = listOf(5L))
        val game = repository.observeGameDetail(1).first()!!

        assertFalse(game.isWishlisted)
        assertTrue(game.isInAnyList)
    }

    @Test
    fun `a game in no list is neither`() = runTest {
        stub(defaultListId = 7L, listIds = emptyList())

        val game = repository.observeGameDetail(1).first()!!

        assertFalse(game.isInAnyList)
        assertFalse(game.isWishlisted)
    }
}
