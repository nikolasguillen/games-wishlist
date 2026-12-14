package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.database.entity.GameListCrossRef
import com.nikolasguillen.questlog.core.database.userdata.ListFingerprintRow
import com.nikolasguillen.questlog.core.database.userdata.SavedGameFingerprintRow
import com.nikolasguillen.questlog.core.database.userdata.UserDataFingerprintRows
import com.nikolasguillen.questlog.core.model.GameStatus
import com.nikolasguillen.questlog.core.model.WishlistIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UserDataFingerprintTest {

    private val wishlist = ListFingerprintRow(
        id = 1, name = "Wishlist", description = "Default", icon = WishlistIcon.HEART, coverImagePath = null
    )
    private val coop = ListFingerprintRow(
        id = 2, name = "Co-op", description = "With friends", icon = null, coverImagePath = "/covers/a.jpg"
    )
    private val eldenRing = SavedGameFingerprintRow(id = 119133, status = GameStatus.PLAYING, priority = 2, notes = "Bow build")
    private val hades = SavedGameFingerprintRow(id = 1, status = null, priority = null, notes = "")

    private val rows = UserDataFingerprintRows(
        lists = listOf(wishlist, coop),
        defaultListId = 1,
        memberships = listOf(GameListCrossRef(gameId = 119133, listId = 2), GameListCrossRef(gameId = 1, listId = 1)),
        ownedPlatformIds = listOf(130, 6),
        savedGames = listOf(eldenRing, hades)
    )

    private val original = rows.fingerprint()

    @Test
    fun `the same rows in a different order give the same fingerprint`() {
        val reordered = UserDataFingerprintRows(
            lists = rows.lists.reversed(),
            defaultListId = rows.defaultListId,
            memberships = rows.memberships.reversed(),
            ownedPlatformIds = rows.ownedPlatformIds.reversed(),
            savedGames = rows.savedGames.reversed()
        )

        assertEquals(original, reordered.fingerprint())
    }

    @Test
    fun `the fingerprint is stable across calls`() {
        assertEquals(original, rows.copy().fingerprint())
    }

    @Test
    fun `changing a list's name, description, icon or cover changes the fingerprint`() {
        assertChanged(rows.withList(coop.copy(name = "Co-op games")))
        assertChanged(rows.withList(coop.copy(description = "With friends!")))
        assertChanged(rows.withList(coop.copy(icon = WishlistIcon.MULTIPLAYER)))
        assertChanged(rows.withList(coop.copy(coverImagePath = "/covers/b.jpg")))
    }

    @Test
    fun `changing the default list changes the fingerprint`() {
        assertChanged(rows.copy(defaultListId = 2))
    }

    @Test
    fun `adding or moving a membership changes the fingerprint`() {
        assertChanged(rows.copy(memberships = rows.memberships + GameListCrossRef(gameId = 1, listId = 2)))
        assertChanged(rows.copy(memberships = listOf(GameListCrossRef(gameId = 119133, listId = 1), rows.memberships[1])))
    }

    @Test
    fun `adding or removing an owned platform changes the fingerprint`() {
        assertChanged(rows.copy(ownedPlatformIds = rows.ownedPlatformIds + 48))
        assertChanged(rows.copy(ownedPlatformIds = listOf(130)))
    }

    @Test
    fun `changing a game's status, priority or notes changes the fingerprint`() {
        assertChanged(rows.withGame(eldenRing.copy(status = GameStatus.COMPLETED)))
        assertChanged(rows.withGame(eldenRing.copy(status = null)))
        assertChanged(rows.withGame(eldenRing.copy(priority = 3)))
        assertChanged(rows.withGame(eldenRing.copy(priority = null)))
        assertChanged(rows.withGame(eldenRing.copy(notes = "Bow build, then magic")))
    }

    @Test
    fun `adding or removing a saved game changes the fingerprint`() {
        assertChanged(rows.copy(savedGames = rows.savedGames + SavedGameFingerprintRow(7, null, 1, "")))
        assertChanged(rows.copy(savedGames = listOf(eldenRing)))
    }

    @Test
    fun `a missing value and an empty one give different fingerprints`() {
        // Notes and descriptions are never null, so the null token is proven on the nullable cover path.
        val noCover = rows.withList(wishlist.copy(coverImagePath = null)).fingerprint()
        val emptyCover = rows.withList(wishlist.copy(coverImagePath = "")).fingerprint()

        assertNotEquals(noCover, emptyCover)
    }

    @Test
    fun `a value cannot slide into the neighbouring field or section`() {
        // An owned platform 2 and no game with id 2, against no owned platform 2 and a game whose id is 2.
        val platformTwo = rows.copy(ownedPlatformIds = listOf(2), savedGames = emptyList())
        val gameTwo = rows.copy(ownedPlatformIds = emptyList(), savedGames = listOf(SavedGameFingerprintRow(2, null, null, "")))

        assertNotEquals(platformTwo.fingerprint(), gameTwo.fingerprint())
        assertNotEquals(
            rows.withList(coop.copy(name = "a", description = "bc")).fingerprint(),
            rows.withList(coop.copy(name = "ab", description = "c")).fingerprint()
        )
    }

    @Test
    fun `fnv1a64 matches the published test vectors`() {
        assertEquals(0xcbf29ce484222325uL.toLong(), fnv1a64("".encodeToByteArray()))
        assertEquals(0xaf63dc4c8601ec8cuL.toLong(), fnv1a64("a".encodeToByteArray()))
        assertEquals(0x85944171f73967e8uL.toLong(), fnv1a64("foobar".encodeToByteArray()))
    }

    private fun assertChanged(changed: UserDataFingerprintRows) {
        assertNotEquals(original, changed.fingerprint())
    }

    private fun UserDataFingerprintRows.withList(list: ListFingerprintRow) =
        copy(lists = lists.map { if (it.id == list.id) list else it })

    private fun UserDataFingerprintRows.withGame(game: SavedGameFingerprintRow) =
        copy(savedGames = savedGames.map { if (it.id == game.id) game else it })
}
